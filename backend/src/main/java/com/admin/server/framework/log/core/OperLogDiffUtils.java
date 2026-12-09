package com.admin.server.framework.log.core;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * 操作日志字段差异比对工具。
 *
 * <p>纯反射实现，不依赖 Spring / MyBatis / 任何业务类型，
 * 放在 {@code framework/log/core} 供全部模块复用。</p>
 */
public class OperLogDiffUtils {

    private static final Map<String, String> FIELD_NAMES = new HashMap<>();

    static {
        FIELD_NAMES.put("nickname", "用户昵称");
        FIELD_NAMES.put("mobile", "手机号码");
        FIELD_NAMES.put("email", "邮箱地址");
        FIELD_NAMES.put("status", "状态");
        FIELD_NAMES.put("deptId", "部门ID");
        FIELD_NAMES.put("roleId", "角色ID");
        FIELD_NAMES.put("postIds", "岗位列表");
        FIELD_NAMES.put("name", "名称");
        FIELD_NAMES.put("code", "编码");
        FIELD_NAMES.put("remark", "备注");
        FIELD_NAMES.put("sort", "排序");
        FIELD_NAMES.put("parentId", "父级ID");
        FIELD_NAMES.put("path", "路由地址");
        FIELD_NAMES.put("component", "组件路径");
        FIELD_NAMES.put("permission", "权限标识");
        FIELD_NAMES.put("icon", "菜单图标");
        FIELD_NAMES.put("title", "标题");
        FIELD_NAMES.put("content", "内容");
        FIELD_NAMES.put("dictType", "字典类型");
        FIELD_NAMES.put("dictName", "字典名称");
        FIELD_NAMES.put("dictLabel", "字典标签");
        FIELD_NAMES.put("dictValue", "字典键值");
        FIELD_NAMES.put("cssClass", "CSS样式");
        FIELD_NAMES.put("cronExpression", "Cron表达式");
        FIELD_NAMES.put("handlerName", "处理器名称");
        FIELD_NAMES.put("retryCount", "重试次数");
        FIELD_NAMES.put("postCode", "岗位编码");
        FIELD_NAMES.put("postName", "岗位名称");
        FIELD_NAMES.put("leaderUserId", "负责人用户ID");
        FIELD_NAMES.put("phone", "联系电话");
        FIELD_NAMES.put("type", "类型");
        FIELD_NAMES.put("listClass", "列表样式");
        FIELD_NAMES.put("noticeType", "通知类型");
        FIELD_NAMES.put("targetType", "发布范围");
        FIELD_NAMES.put("targetIds", "目标ID列表");
        FIELD_NAMES.put("channels", "发布渠道");
        FIELD_NAMES.put("dataScope", "数据范围");
        FIELD_NAMES.put("dataScopeDeptIds", "数据范围部门");
        FIELD_NAMES.put("menuIds", "菜单权限");
        FIELD_NAMES.put("avatar", "头像");
        FIELD_NAMES.put("sex", "性别");
    }

    /** 数据范围枚举：与 sys_role.data_scope 的取值保持一致 */
    private static final Map<Integer, String> DATA_SCOPE_LABELS = Map.of(
            1, "全部数据",
            2, "自定义部门",
            3, "本部门",
            4, "本部门及以下",
            5, "仅本人"
    );

    /** 通用状态枚举：0 停用、1 启用，2/3 用于用户注册审核状态 */
    private static final Map<Integer, String> STATUS_LABELS = Map.of(
            0, "停用",
            1, "启用",
            2, "待审核",
            3, "审核未通过"
    );

    public static List<String> diff(Object oldObj, Object newObj) {
        return diff(oldObj, newObj, Map.of());
    }

    /**
     * 带字段值格式化器的差异比对。
     *
     * <p>框架层不能依赖部门/岗位等业务查询，由调用方传入 {@code 字段名 -> 展示值} 的解析器，
     * 例如把 {@code deptId} 的 {@code 2 -> 3} 展示成部门名称。</p>
     */
    public static List<String> diff(Object oldObj, Object newObj,
                                    Map<String, Function<Object, String>> valueFormatters) {
        List<String> diffs = new ArrayList<>();
        if (oldObj == null || newObj == null) {
            return diffs;
        }
        Map<String, Function<Object, String>> formatters =
                valueFormatters == null ? Map.of() : valueFormatters;
        Class<?> newClazz = newObj.getClass();
        Class<?> oldClazz = oldObj.getClass();

        for (Field newField : newClazz.getDeclaredFields()) {
            String fieldName = newField.getName();
            if ("id".equals(fieldName) || "serialVersionUID".equals(fieldName) || "children".equals(fieldName)) {
                continue;
            }
            String chineseName = FIELD_NAMES.getOrDefault(fieldName, fieldName);
            try {
                newField.setAccessible(true);
                Object newVal = newField.get(newObj);

                Field oldField = null;
                try {
                    oldField = oldClazz.getDeclaredField(fieldName);
                } catch (NoSuchFieldException e) {
                    Class<?> currentClass = oldClazz.getSuperclass();
                    while (currentClass != null && oldField == null) {
                        try {
                            oldField = currentClass.getDeclaredField(fieldName);
                        } catch (NoSuchFieldException ex) {
                            currentClass = currentClass.getSuperclass();
                        }
                    }
                }

                if (oldField != null) {
                    oldField.setAccessible(true);
                    Object oldVal = oldField.get(oldObj);

                    if (!Objects.equals(oldVal, newVal)) {
                        // null、空白字符串、空集合视为同一种「空」，避免「空 -> []」这类无意义变更
                        if (isBlankLike(oldVal) && isBlankLike(newVal)) {
                            continue;
                        }

                        String oldStr = formatVal(fieldName, oldVal, formatters);
                        String newStr = formatVal(fieldName, newVal, formatters);
                        diffs.add(chineseName + ": " + oldStr + " -> " + newStr);
                    }
                }
            } catch (Exception e) {
                // 单个字段反射失败不影响其余字段的比对
            }
        }
        return diffs;
    }

    /** null、空白字符串、空集合/空数组/空 Map 统一视为「空」 */
    private static boolean isBlankLike(Object val) {
        if (val == null) {
            return true;
        }
        if (val instanceof String s) {
            return s.isBlank();
        }
        if (val instanceof Collection<?> c) {
            return c.isEmpty();
        }
        if (val instanceof Map<?, ?> m) {
            return m.isEmpty();
        }
        if (val.getClass().isArray()) {
            return Array.getLength(val) == 0;
        }
        return false;
    }

    private static String formatVal(String fieldName, Object val,
                                    Map<String, Function<Object, String>> formatters) {
        Function<Object, String> formatter = formatters.get(fieldName);
        if (formatter != null) {
            try {
                String formatted = formatter.apply(val);
                if (formatted != null) {
                    return formatted;
                }
            } catch (Exception e) {
                // 业务格式化失败时回退默认展示，不能因为查名称失败丢掉整条变更
            }
        }
        if (val == null) {
            return "空";
        }
        if ("status".equals(fieldName)) {
            if (val instanceof Integer) {
                return STATUS_LABELS.getOrDefault((Integer) val, val.toString());
            }
            if (val instanceof Boolean) {
                return (Boolean) val ? "启用" : "停用";
            }
        }
        if ("dataScope".equals(fieldName) && val instanceof Integer) {
            return DATA_SCOPE_LABELS.getOrDefault((Integer) val, val.toString());
        }
        if (val instanceof Boolean) {
            return (Boolean) val ? "是" : "否";
        }
        return val.toString();
    }
}
