package com.itheima.ms.web.driver.service.impl;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.itheima.auth.sdk.dto.LoginDTO;
import com.itheima.chaincloud.api.auth.AuthFeign;
import com.itheima.chaincloud.common.exception.CCWebException;
import com.itheima.chaincloud.common.util.HttpUtil;
import com.itheima.ms.web.driver.service.LoginService;
import com.itheima.ms.web.driver.vo.request.AccountLoginVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LoginServiceImpl implements LoginService {

    private final AuthFeign authFeign;

    @Override
    public String accountLogin(AccountLoginVO accountLoginVO) {
        if (ObjectUtil.isEmpty(accountLoginVO) || StrUtil.hasBlank(accountLoginVO.getAccount(), accountLoginVO.getPassword())) {
            throw new CCWebException("用户名或密码不能为空");
        }
        String loginIp = HttpUtil.getClientIp();
        String deviceInfo = HttpUtil.getDeviceInfo();
        LoginDTO loginDTO = this.authFeign.login(accountLoginVO.getAccount(), accountLoginVO.getPassword(), 3, loginIp, deviceInfo);
        if (ObjectUtil.isEmpty(loginDTO) || ObjectUtil.isEmpty(loginDTO.getToken())) {
            throw new CCWebException("用户名或密码错误");
        }
        return loginDTO.getToken().getToken();
    }
}
