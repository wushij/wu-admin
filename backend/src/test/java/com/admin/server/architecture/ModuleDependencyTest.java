package com.admin.server.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 模块依赖架构守卫。
 *
 * <p><b>两层规则：</b></p>
 * <ol>
 *   <li><b>迁移期基线</b>：保证 {@code framework}、{@code common} 不被 {@code modules} 反向依赖；</li>
 *   <li><b>目标架构</b>：约束 {@code platform}（底座）与 {@code business}（业务）的依赖方向。</li>
 * </ol>
 *
 * <p>目标架构规则在第 0 阶段先落地，此时 {@code business}/{@code platform} 包尚未创建，
 * 因此统一加 {@code allowEmptyShould(true)}，等第 1、2 阶段填充代码后自动生效。</p>
 */
public class ModuleDependencyTest {

    private static final String BUSINESS = "com.admin.server.business..";
    private static final String PLATFORM = "com.admin.server.platform..";

    /** 业务层与平台层的领域包（统称 domain） */
    private static final String[] DOMAIN_PACKAGES = {
            "com.admin.server.business.*.domain..",
            "com.admin.server.platform.*.domain.."
    };

    /** 业务层与平台层的基础设施包 */
    private static final String[] INFRASTRUCTURE_PACKAGES = {
            "com.admin.server.business.*.infrastructure..",
            "com.admin.server.platform.*.infrastructure.."
    };

    /**
     * 上层包：不得看到 PO（规则 ③ 使用）。
     *
     * <p>business 的 interfaces 严格禁 PO；platform 属「分层不建模」档位，
     * interfaces 允许以 PO 作为 CRUD 数据载体，故不纳入本列表。</p>
     */
    private static final String[] UPPER_LAYER_PACKAGES = {
            "com.admin.server.business.*.interfaces..",
            "com.admin.server.business.*.api..",
            "com.admin.server.business.*.domain..",
            "com.admin.server.platform.*.api..",
            "com.admin.server.platform.*.domain.."
    };

    private final JavaClasses classes = new ClassFileImporter()
            // 只约束生产代码：测试类允许跨模块做集成验证
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.admin.server");

    // ═══════════════════════════════════════════════════════════════════
    // 一、底层纯净性规则
    // ═══════════════════════════════════════════════════════════════════

    @Test
    void testFrameworkMustNotDependOnBusinessOrPlatform() {
        noClasses().that().resideInAPackage("com.admin.server.framework..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(BUSINESS, PLATFORM)
                .because("framework 是框架基础设施层，严禁反向依赖业务或平台能力")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void testCommonMustNotDependOnBusinessOrPlatform() {
        noClasses().that().resideInAPackage("com.admin.server.common..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(BUSINESS, PLATFORM)
                .because("common 是底层通用基础层，严禁反向依赖业务或平台能力")
                .allowEmptyShould(true)
                .check(classes);
    }

    // ═══════════════════════════════════════════════════════════════════
    // 二、目标架构规则（第 0 阶段先落地，允许空匹配）
    // ═══════════════════════════════════════════════════════════════════

    /** 规则 ①：domain 零框架依赖 */
    @Test
    void domainMustNotDependOnFramework() {
        noClasses().that().resideInAnyPackage(DOMAIN_PACKAGES)
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "org.springframework..",
                        "com.baomidou..",
                        "com.admin.server.common..",
                        "com.admin.server.framework..",
                        "jakarta..")
                .because("领域层必须零框架与基础设施依赖，可脱离容器单测")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 规则 ②：domain 不得依赖 infrastructure */
    @Test
    void domainMustNotDependOnInfrastructure() {
        noClasses().that().resideInAnyPackage(DOMAIN_PACKAGES)
                .should().dependOnClassesThat()
                .resideInAnyPackage(INFRASTRUCTURE_PACKAGES)
                .because("领域层通过仓储接口与外部交互，不得直接依赖实现")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ③：PO 不得泄露到上层。
     *
     * <p><b>business 的 interfaces / api / domain 严格禁 PO</b>：接口层与契约层不得把持久化对象
     * 暴露给前端或兄弟上下文，领域层不得依赖任何持久化模型。</p>
     *
     * <p><b>platform 的 interfaces 允许使用 PO</b>：platform 六模块属「分层不建模」档位，
     * 以 PO 作为 CRUD 数据载体，避免为简单单表再造一层 DTO；但 platform 的 {@code api}、
     * {@code domain} 仍严格禁 PO，跨模块契约不得泄露持久化模型。这一例外与 README
     * 「模块建模档位」表保持一致。</p>
     *
     * <p><b>application 层允许使用 PO</b>：应用层承担编排与数据搬运，简单 CRUD 场景下为 PO 再造一层
     * 领域对象属于过度设计；需要严格领域建模的业务（如 workorder）仍应通过聚合根与仓储隔离 PO，
     * 这属于设计自律而非守卫强制。</p>
     */
    @Test
    void persistenceObjectsMustNotLeakToUpperLayers() {
        noClasses().that().resideInAnyPackage(UPPER_LAYER_PACKAGES)
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "com.admin.server.business.*.infrastructure.persistence.po..",
                        "com.admin.server.platform.*.infrastructure.persistence.po..")
                .because("business 的 interfaces/api/domain 与 platform 的 api/domain 不得依赖 PO")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 规则 ④：业务之间禁止互相依赖（跨业务只能走 api/ 契约接口，禁止依赖 api.impl 实现） */
    @Test
    void businessContextsMustNotDependOnEachOther() {
        DescribedPredicate<JavaClass> targetIsBusinessApiContract =
                resideInAnyPackage("com.admin.server.business.*.api..")
                        .and(DescribedPredicate.not(resideInAnyPackage("com.admin.server.business.*.api.impl..")));
        SlicesRuleDefinition.slices()
                .matching("com.admin.server.business.(*)..")
                .should().notDependOnEachOther()
                .ignoreDependency(
                        DescribedPredicate.alwaysTrue(),
                        targetIsBusinessApiContract)
                .because("业务之间只能通过 api/ 契约通信，不允许任何跨业务直接依赖或引用 api.impl")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 规则 ⑤：业务可依赖底座，但只能依赖其 api/ */
    @Test
    void businessMustOnlyUsePlatformApi() {
        noClasses().that().resideInAPackage(BUSINESS)
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "com.admin.server.platform.*.domain..",
                        "com.admin.server.platform.*.application..",
                        "com.admin.server.platform.*.infrastructure..",
                        "com.admin.server.platform.*.interfaces..")
                .because("业务依赖底座能力必须走 platform/*/api")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 规则 ⑥：平台底座不得反向依赖业务 */
    @Test
    void platformMustNotDependOnBusiness() {
        noClasses().that().resideInAPackage(PLATFORM)
                .should().dependOnClassesThat()
                .resideInAPackage(BUSINESS)
                .because("底座不能认识业务，否则新业务无法独立接入")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 规则 ⑦：api/ 内部契约不得依赖 Web 类型 */
    @Test
    void internalApiMustNotDependOnWebTypes() {
        noClasses().that().resideInAnyPackage(
                        "com.admin.server.business.*.api..", "com.admin.server.platform.*.api..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "jakarta.servlet..",
                        "org.springframework.web..",
                        "com.admin.server.common.core.CommonResult..")
                .because("内部契约必须与传输协议无关")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ⑨：样板业务（workorder）的应用层不得反向依赖基础设施与接口层。
     *
     * <p>应用层通过 {@code application/port} 的读模型端口访问持久化，
     * 通过 {@code application/dto/view} 的读模型传递数据；接口层负责 View → VO 转换。
     * 这是「新业务接入」的参考基线，后续其他业务域应按同一口径收敛后再纳入规则。</p>
     */
    @Test
    void workorderApplicationMustNotDependOnInfrastructureOrInterfaces() {
        noClasses().that().resideInAPackage("com.admin.server.business.workorder.application..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "com.admin.server.business.workorder.infrastructure..",
                        "com.admin.server.business.workorder.interfaces..")
                .because("应用层只能依赖端口与读模型，不得直接依赖持久化实现或接口层协议对象")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ⑩：内部契约实现（api/impl）不得依赖接口层协议对象。
     */
    @Test
    void apiImplementationMustNotDependOnInterfaces() {
        noClasses().that().resideInAnyPackage("com.admin.server.business.*.api.impl..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("com.admin.server.business.*.interfaces..")
                .because("跨上下文契约只暴露纯数据模型，不得把 interfaces 的 VO/Command 泄露给消费方")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ⑪：platform 内部模块之间只能依赖 api 契约。
     *
     * <p>iam/config/security/messaging/support/assistant 是平台底座的六个上下文，
     * 兄弟模块之间只允许引用对方的 {@code api/} 包（纯数据契约与 Facade 接口），
     * 禁止直连 application/infrastructure/interfaces/domain。这是 P0-1 改造后的
     * 强制边界，防止「包名拆开了、代码仍然互相穿透」回潮。</p>
     */
    @Test
    void platformContextsMustOnlyDependOnEachOtherApis() {
        DescribedPredicate<JavaClass> targetIsPlatformApiContract =
                resideInAnyPackage("com.admin.server.platform.*.api..");
        SlicesRuleDefinition.slices()
                .matching("com.admin.server.platform.(*)..")
                .should().notDependOnEachOther()
                .ignoreDependency(DescribedPredicate.alwaysTrue(), targetIsPlatformApiContract)
                .because("平台底座内部模块之间只能通过 api/ 契约通信，禁止直连 application/infrastructure/interfaces")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ⑫：platform 的 api 契约不得依赖本模块或兄弟模块的实现层。
     *
     * <p>{@code api/} 是跨模块契约，必须保持纯数据与接口定义；
     * 允许依赖 common/shared 的通用类型，但不得引用任何
     * {@code application}/{@code infrastructure}/{@code interfaces} 实现包。</p>
     */
    @Test
    void platformApiMustNotDependOnImplementations() {
        noClasses().that().resideInAnyPackage("com.admin.server.platform.*.api..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "com.admin.server.platform.*.application..",
                        "com.admin.server.platform.*.infrastructure..",
                        "com.admin.server.platform.*.interfaces..")
                .because("api 契约不得反向依赖实现层，否则模块边界会被实现细节污染")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ⑬：payment 的应用层不得反向依赖基础设施与接口层。
     *
     * <p>与 workorder 规则 ⑨ 对称：payment 是「轻量端口」档位，应用层通过
     * {@code application/port} 访问外部能力，不得直连持久化实现或接口层协议对象。</p>
     */
    @Test
    void paymentApplicationMustNotDependOnInfrastructureOrInterfaces() {
        noClasses().that().resideInAPackage("com.admin.server.business.payment.application..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "com.admin.server.business.payment.infrastructure..",
                        "com.admin.server.business.payment.interfaces..")
                .because("应用层只能依赖端口，不得直接依赖持久化实现或接口层协议对象")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ⑭：共享内核不得认识任何上层模块。
     *
     * <p>{@code shared/} 只承载聚合根、值对象、领域事件、领域异常等通用抽象，
     * 被 platform 与 business 共同依赖，因此严禁反向依赖二者，否则会形成
     * 「共享内核 → 上层模块 → 共享内核」的循环。</p>
     */
    @Test
    void sharedKernelMustNotDependOnPlatformOrBusiness() {
        noClasses().that().resideInAPackage("com.admin.server.shared..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(BUSINESS, PLATFORM)
                .because("共享内核必须保持通用抽象，不得认识任何具体业务或平台模块")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** 规则 ⑮：共享内核的领域层必须零框架依赖。 */
    @Test
    void sharedDomainMustNotDependOnFramework() {
        noClasses().that().resideInAPackage("com.admin.server.shared.domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "org.springframework..",
                        "com.baomidou..",
                        "com.admin.server.common..",
                        "com.admin.server.framework..",
                        "jakarta..")
                .because("共享内核的领域抽象必须零框架依赖，可脱离容器单测")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 规则 ⑯：{@code shared.domain.event} 只允许通用事件抽象。
     *
     * <p>具体业务事件必须定义在语义所有方或发布方的 {@code api/} 包，放入 shared 会让
     * 互不相关的上下文被迫共享业务语义，并掩盖真实依赖方向。新增通用事件基类时，
     * 同步维护本白名单。</p>
     */
    @Test
    void sharedEventPackageMustOnlyContainGenericAbstractions() {
        Set<String> allowed = Set.of("DomainEvent", "DomainEventPublisher");
        Set<String> actual = classes.stream()
                .filter(javaClass -> "com.admin.server.shared.domain.event".equals(javaClass.getPackageName()))
                .map(JavaClass::getSimpleName)
                .collect(Collectors.toSet());
        Set<String> unexpected = new TreeSet<>(actual);
        unexpected.removeAll(allowed);
        assertTrue(unexpected.isEmpty(),
                "shared.domain.event 只允许通用事件抽象 " + allowed + "，发现具体业务事件：" + unexpected
                        + "；请下沉到对应模块的 api/ 包");
    }

    /**
     * 规则 ⑧：严禁新架构反向引用已废弃的 legacy {@code modules} 包。
     */
    @Test
    void newArchitectureMustNotDependOnLegacyModules() {
        noClasses().that().resideInAnyPackage(BUSINESS, PLATFORM)
                .should().dependOnClassesThat()
                .resideInAPackage("com.admin.server.modules..")
                .because("modules 目录已废除，业务与底座严禁再出现任何 legacy 包引用")
                .allowEmptyShould(true)
                .check(classes);
    }

    // ═══════════════════════════════════════════════════════════════════
    // 三、platform 分层滑移守卫
    // ═══════════════════════════════════════════════════════════════════

    /**
     * 规则 ⑰：platform 应用层不得反向依赖接口层协议对象。
     *
     * <p>应用层应只表达用例与领域语言，不应认识 HTTP 的 ReqVO/RespVO；
     * 否则同一用例无法被 MQ 消费者、定时任务或工具调用复用，且 VO 调整会直接波及应用层。</p>
     *
     * <p><b>存量处理：</b>当前 platform 六个上下文中仍有 55 个文件直接引用
     * {@code interfaces.vo}，属于迁移期债务。本规则采用「显式基线」策略：
     * 基线内的存量违规允许通过，任何<b>新增</b>违规立即失败。
     * 每清理一批存量，请同步删减基线文件；清零后删除基线文件并改为直接断言。</p>
     *
     * <p>基线文件缺失时测试会生成当前快照并失败，避免基线与代码同时丢失后
     * 规则被静默绕过。</p>
     */
    @Test
    void platformApplicationMustNotDependOnInterfaces() throws IOException {
        Path baselineFile = Path.of("src/test/resources/archunit/platform-application-to-interfaces.baseline");

        Set<String> current = classes.stream()
                .filter(ModuleDependencyTest::isPlatformApplication)
                .flatMap(source -> source.getDirectDependenciesFromSelf().stream()
                        .map(dependency -> dependency.getTargetClass())
                        .filter(ModuleDependencyTest::isPlatformInterfaces)
                        .map(target -> source.getName() + " -> " + target.getName()))
                .collect(Collectors.toCollection(TreeSet::new));

        assertNoNewClassDependencies(baselineFile, current,
                "platform application → interfaces",
                "应用层只能依赖应用 DTO 与端口，不得反向依赖 interfaces 的 VO/ReqVO");
    }

    private static boolean isPlatformApplication(JavaClass javaClass) {
        String packageName = javaClass.getPackageName();
        return packageName.startsWith("com.admin.server.platform.")
                && hasPackageSegment(javaClass, "application");
    }

    private static boolean isPlatformInterfaces(JavaClass javaClass) {
        String packageName = javaClass.getPackageName();
        return packageName.startsWith("com.admin.server.platform.")
                && hasPackageSegment(javaClass, "interfaces");
    }

    private static boolean hasPackageSegment(JavaClass javaClass, String segment) {
        for (String part : javaClass.getPackageName().split("\\.")) {
            if (part.equals(segment)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 类级依赖基线断言：允许存量，禁止新增。
     *
     * <p>基线只记录「源类 → 目标类」，不记录方法签名与字段类型，
     * 避免正常的方法重命名、参数调整引发无关误报。</p>
     */
    private void assertNoNewClassDependencies(Path baselineFile, Set<String> current,
                                              String ruleName, String reason) throws IOException {
        if (!Files.exists(baselineFile)) {
            Files.createDirectories(baselineFile.getParent());
            Files.write(baselineFile, current.stream().sorted().toList(), StandardCharsets.UTF_8);
            fail("已生成存量基线 " + baselineFile.toAbsolutePath() + "，共 " + current.size()
                    + " 条 " + ruleName + " 违规；请审查后提交到版本库");
        }

        Set<String> baseline = Files.readAllLines(baselineFile, StandardCharsets.UTF_8).stream()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> added = new TreeSet<>(current);
        added.removeAll(baseline);
        Set<String> removed = new TreeSet<>(baseline);
        removed.removeAll(current);

        assertTrue(added.isEmpty(),
                "新增 " + ruleName + " 违规（" + reason + "）：\n" + String.join("\n", added)
                        + (removed.isEmpty() ? "" : "\n以下存量已清理，可同步从基线删除：\n" + String.join("\n", removed)));
    }

    /**
     * 规则 ⑱：platform 接口层不得依赖基础设施服务。
     *
     * <p>controller 允许以 PO 作为 CRUD 数据载体（与规则 ③ 的 platform 豁免同口径），
     * 但缓存、DAO、Mapper 属于基础设施实现，必须经 application 收敛；
     * 否则用例边界被绕过，缓存刷新、事务与审计逻辑会散落在 HTTP 层。</p>
     *
     * <p>converter 暂不纳入：当前 3 个 controller 使用 PO ↔ VO 转换器，
     * 与 PO 载体属于同一豁免口径；后续可随 application DTO 收敛一并消解。</p>
     */
    @Test
    void platformInterfacesMustNotDependOnInfrastructureServices() {
        noClasses().that().resideInAnyPackage("com.admin.server.platform.*.interfaces..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "com.admin.server.platform.*.infrastructure.cache..",
                        "com.admin.server.platform.*.infrastructure.persistence.dao..",
                        "com.admin.server.platform.*.infrastructure.persistence.mapper..")
                .because("controller 只能通过 application 触达基础设施，不得直接依赖缓存/DAO/Mapper")
                .allowEmptyShould(true)
                .check(classes);
    }
}
