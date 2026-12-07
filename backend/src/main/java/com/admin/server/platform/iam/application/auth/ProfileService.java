package com.admin.server.platform.iam.application.auth;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.iam.interfaces.vo.*;
import com.admin.server.platform.config.api.LoginLogFacade;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

public interface ProfileService {

    Map<String, Object> getProfile(Long userId);

    void updateProfile(Long userId, ProfileUpdateReqVO reqVO);

    String sendMobileBindSmsCode(Long userId, ProfileMobileBindSmsCodeReqVO reqVO, String clientIp);

    void bindMobile(Long userId, ProfileMobileBindReqVO reqVO);

    String sendEmailBindCode(Long userId, ProfileEmailCodeReqVO reqVO);

    void bindEmail(Long userId, ProfileEmailBindReqVO reqVO);

    void changePassword(Long userId, ChangePasswordReqVO reqVO);

    String sendPasswordResetSmsCode(Long userId, ProfilePasswordSmsCodeReqVO reqVO, String clientIp);

    void resetPasswordBySms(Long userId, ProfilePasswordSmsResetReqVO reqVO);

    String sendPasswordResetEmailCode(Long userId);

    void resetPasswordByEmail(Long userId, ProfilePasswordEmailResetReqVO reqVO);

    String uploadAvatar(Long userId, MultipartFile file);

    PageResult<LoginLogFacade.LoginLogInfo> myLoginLogs(Long userId, PageParam pageParam);
}
