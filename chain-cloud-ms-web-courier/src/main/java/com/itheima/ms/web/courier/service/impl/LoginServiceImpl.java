package com.itheima.ms.web.courier.service.impl;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.itheima.auth.sdk.dto.LoginDTO;
import com.itheima.chaincloud.api.auth.AuthFeign;
import com.itheima.chaincloud.common.util.HttpUtil;
import com.itheima.chaincloud.common.vo.R;
import com.itheima.ms.web.courier.service.LoginService;
import com.itheima.ms.web.courier.vo.login.AccountLoginVO;
import com.itheima.ms.web.courier.vo.login.LoginVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class LoginServiceImpl implements LoginService {

    private final AuthFeign authFeign;

    /**
     * 根据用户名和密码进行登录
     *
     * @param accountLoginVO 登录信息
     * @return token
     */
    @Override
    public R<LoginVO> accountLogin(AccountLoginVO accountLoginVO) {
        if (ObjectUtil.isEmpty(accountLoginVO) || StrUtil.hasBlank(accountLoginVO.getAccount(), accountLoginVO.getPassword())) {
            return R.error("用户名或密码不能为空");
        }
        String loginIp = HttpUtil.getClientIp();
        String deviceInfo = HttpUtil.getDeviceInfo();
        LoginDTO loginDTO = this.authFeign.login(accountLoginVO.getAccount(), accountLoginVO.getPassword(), 2, loginIp, deviceInfo);
        if (ObjectUtil.isEmpty(loginDTO) || ObjectUtil.isEmpty(loginDTO.getToken())) {
            return R.error("用户名或密码错误");
        }
        return R.success(LoginVO.builder().token(loginDTO.getToken().getToken()).build());
    }
}
