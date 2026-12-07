package com.admin.server.testsupport;

import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalFormPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalRecordPO;
import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.DictDataDO;
import com.admin.server.platform.config.infrastructure.persistence.po.LoginLogDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.ChatGroupDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.ChatGroupMemberDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.ChatGroupMessageDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.ChatMessageDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.UserBlacklistDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.MenuDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.NoticeDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;

/**
 * 纯单元测试中构造 {@link com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper}
 * 需要预先初始化实体元数据，否则会抛 MybatisPlusException。
 */
public abstract class MybatisLambdaTestBase {

    @BeforeAll
    static void initLambdaEntityCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, UserDO.class);
        TableInfoHelper.initTableInfo(assistant, MenuDO.class);
        TableInfoHelper.initTableInfo(assistant, UserBlacklistDO.class);
        TableInfoHelper.initTableInfo(assistant, ChatGroupMemberDO.class);
        TableInfoHelper.initTableInfo(assistant, ChatMessageDO.class);
        TableInfoHelper.initTableInfo(assistant, ChatGroupMessageDO.class);
        TableInfoHelper.initTableInfo(assistant, DeptDO.class);
        TableInfoHelper.initTableInfo(assistant, RoleDO.class);
        TableInfoHelper.initTableInfo(assistant, ApprovalFormPO.class);
        TableInfoHelper.initTableInfo(assistant, ApprovalRecordPO.class);
        TableInfoHelper.initTableInfo(assistant, NoticeDO.class);
        TableInfoHelper.initTableInfo(assistant, LoginLogDO.class);
        TableInfoHelper.initTableInfo(assistant, DictDataDO.class);
        TableInfoHelper.initTableInfo(assistant, ChatGroupDO.class);
    }
}
