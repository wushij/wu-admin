package com.admin.server.platform.support.application.gen.impl;
import com.admin.server.platform.iam.api.MenuCommandFacade;

import com.admin.server.platform.support.infrastructure.persistence.mapper.GenTableColumnMapper;
import com.admin.server.platform.support.infrastructure.persistence.mapper.GenTableMapper;
import com.admin.server.platform.support.infrastructure.persistence.po.GenTableColumnDO;
import com.admin.server.platform.support.infrastructure.persistence.po.GenTableDO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GenTableServiceImpl 代码生成路径与模板架构合规校验")
class GenTableServiceImplTemplateTest {

    @Mock
    private GenTableMapper genTableMapper;
    @Mock
    private GenTableColumnMapper genTableColumnMapper;
    @Mock
    private MenuCommandFacade menuCommandFacade;
    @Mock
    private PlatformTransactionManager transactionManager;

    private GenTableServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new GenTableServiceImpl(genTableMapper, genTableColumnMapper,
                menuCommandFacade, transactionManager);
    }

    private void mockSampleTable() {
        GenTableDO table = new GenTableDO();
        table.setId(1L);
        table.setTableName("biz_asset");
        table.setTableComment("资产信息");
        table.setClassName("Asset");
        table.setModuleName("asset");
        table.setBusinessName("asset");
        table.setFunctionName("资产");
        table.setAuthor("tester");
        table.setFormLayout("vertical");
        table.setDeleted(0);

        GenTableColumnDO pk = new GenTableColumnDO();
        pk.setColumnName("id");
        pk.setColumnComment("主键");
        pk.setJavaType("Long");
        pk.setJavaField("id");
        pk.setIsPk(1);
        pk.setIsList(1);
        pk.setIsQuery(0);
        pk.setIsInsert(0);
        pk.setIsEdit(0);

        GenTableColumnDO nameCol = new GenTableColumnDO();
        nameCol.setColumnName("asset_name");
        nameCol.setColumnComment("资产名称");
        nameCol.setJavaType("String");
        nameCol.setJavaField("assetName");
        nameCol.setIsPk(0);
        nameCol.setIsList(1);
        nameCol.setIsQuery(1);
        nameCol.setQueryType("LIKE");
        nameCol.setIsInsert(1);
        nameCol.setIsEdit(1);

        when(genTableMapper.selectById(1L)).thenReturn(table);
        when(genTableColumnMapper.selectByTableId(1L)).thenReturn(List.of(pk, nameCol));
    }

    @Test
    @DisplayName("生成代码模板：Controller 不引用 PO，Dao 不反向依赖 interfaces")
    void previewCode_isolatesPoFromUpperLayers() {
        mockSampleTable();

        Map<String, String> code = service.previewCode(1L);

        assertTrue(code.containsKey("PO.java"));
        assertTrue(code.containsKey("DTO.java"));
        assertTrue(code.containsKey("VO.java"));
        assertTrue(code.containsKey("SaveReqVO.java"));
        assertTrue(code.containsKey("Dao.java"));
        assertTrue(code.containsKey("Service.java"));
        assertTrue(code.containsKey("ServiceImpl.java"));
        assertTrue(code.containsKey("Controller.java"));

        assertTrue(code.get("PO.java").contains("public class AssetPO extends BaseDO"));
        assertTrue(code.get("DTO.java").contains("public class AssetDTO"));
        assertTrue(code.get("VO.java").contains("private Long id;"));
        // 接口层与 Service 契约只依赖 DTO/VO，不泄露持久化对象 PO
        assertFalse(code.get("Controller.java").contains("infrastructure.persistence.po"));
        assertFalse(code.get("Service.java").contains("infrastructure.persistence.po"));
        assertTrue(code.get("Service.java").contains("AssetDTO"));
        assertTrue(code.get("Controller.java").contains("BeanMappingUtils"));
        // ServiceImpl 在应用层内部通过 BeanMappingUtils 与 Dao 的 PO 交互
        assertTrue(code.get("ServiceImpl.java").contains("infrastructure.persistence.po"));
        assertTrue(code.get("ServiceImpl.java").contains("BeanMappingUtils"));
        // infrastructure 的 Dao 不得反向依赖 interfaces 的 VO/DTO
        assertFalse(code.get("Dao.java").contains("interfaces.vo"));
        assertFalse(code.get("Dao.java").contains("interfaces.dto"));
    }

    @Test
    @DisplayName("生成 Java 源码全链路编译：PO/DTO/VO/Mapper/Dao/Service/Controller 无类型或签名错误")
    void previewCode_generatedJavaFilesCompileCleanly() throws IOException {
        mockSampleTable();
        byte[] zipBytes = service.generateCode(new Long[]{1L});
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "当前 JDK 环境应提供 JavaCompiler");

        Path tempDir = Files.createTempDirectory("gen-compile-test-");
        try {
            List<Path> javaFiles = new ArrayList<>();
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (!entry.getName().endsWith(".java")) {
                        continue;
                    }
                    Path target = tempDir.resolve(entry.getName());
                    Files.createDirectories(target.getParent());
                    Files.write(target, zis.readAllBytes());
                    javaFiles.add(target);
                }
            }
            assertTrue(javaFiles.size() >= 9, "应产出完整 9 个 Java 模板文件");

            Path outDir = Files.createDirectories(tempDir.resolve("classes"));
            DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
            try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
                List<String> options = List.of("-classpath", resolveRuntimeClasspath(), "-d", outDir.toString());
                Iterable<? extends JavaFileObject> units = fileManager.getJavaFileObjectsFromPaths(javaFiles);
                Boolean ok = compiler.getTask(null, fileManager, diagnostics, options, null, units).call();
                String errors = diagnostics.getDiagnostics().stream()
                        .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                        .map(d -> d.getSource().getName() + ":" + d.getLineNumber() + " " + d.getMessage(null))
                        .collect(Collectors.joining("\n"));
                assertTrue(Boolean.TRUE.equals(ok), "生成代码应可直接通过 javac 编译:\n" + errors);
            }
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    @DisplayName("ZIP 导出路径：PO/DTO/VO/SaveReqVO/Dao 均落在正确分层目录")
    void generateCode_putsAllFilesInCorrectDirectories() throws Exception {
        mockSampleTable();

        byte[] zipBytes = service.generateCode(new Long[]{1L});
        List<String> entries = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.add(entry.getName());
            }
        }

        assertTrue(entries.contains("backend/business/asset/infrastructure/persistence/po/asset/AssetPO.java"));
        assertTrue(entries.contains("backend/business/asset/application/dto/asset/AssetDTO.java"));
        assertTrue(entries.contains("backend/business/asset/interfaces/vo/asset/AssetVO.java"));
        assertTrue(entries.contains("backend/business/asset/interfaces/dto/asset/AssetSaveReqVO.java"));
        assertTrue(entries.contains("backend/business/asset/infrastructure/persistence/dao/asset/AssetDao.java"));
        assertFalse(entries.stream().anyMatch(e -> e.endsWith("AssetDO.java")), "不应再生成 DO.java: " + entries);
        assertFalse(entries.contains("VO.java"), "VO.java 不应落入 zip 根目录");
        assertFalse(entries.contains("SaveReqVO.java"), "SaveReqVO.java 不应落入 zip 根目录");
    }

    private String resolveRuntimeClasspath() {
        Set<String> cp = new LinkedHashSet<>();
        String surefireCp = System.getProperty("surefire.test.class.path");
        if (surefireCp != null && !surefireCp.isBlank()) {
            for (String p : surefireCp.split(File.pathSeparator)) {
                cp.add(p);
            }
        }
        String javaCp = System.getProperty("java.class.path");
        if (javaCp != null && !javaCp.isBlank()) {
            for (String p : javaCp.split(File.pathSeparator)) {
                cp.add(p);
            }
        }
        ClassLoader cl = getClass().getClassLoader();
        while (cl != null) {
            if (cl instanceof URLClassLoader urlCl) {
                for (URL url : urlCl.getURLs()) {
                    try {
                        cp.add(Path.of(url.toURI()).toString());
                    } catch (Exception ignored) {
                    }
                }
            }
            cl = cl.getParent();
        }
        return String.join(File.pathSeparator, cp);
    }

    private void deleteRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted((a, b) -> b.compareTo(a))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
        }
    }
}
