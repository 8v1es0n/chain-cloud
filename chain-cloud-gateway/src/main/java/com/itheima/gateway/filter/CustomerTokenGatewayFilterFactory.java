package com.itheima.gateway.filter;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.ObjectUtil;
import com.itheima.auth.sdk.dto.AuthUserInfoDTO;
import com.itheima.chaincloud.common.constant.Constants;
import com.itheima.chaincloud.common.util.JwtUtils;
import com.itheima.gateway.config.MyConfig;
import com.itheima.gateway.properties.JwtProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Map;

/**
 * 用户端token拦截处理
 */
@Slf4j
@Component
public class CustomerTokenGatewayFilterFactory extends AbstractGatewayFilterFactory<Object> implements AuthFilter {

    @Resource
    private MyConfig myConfig;

    @Resource
    private JwtProperties jwtProperties;

    @Override
    public GatewayFilter apply(Object config) {
        return new TokenGatewayFilter(this.myConfig, this);
    }

    @Override
    public AuthUserInfoDTO check(String token) {
        Map<String, Object> claims = JwtUtils.checkToken(token, this.jwtProperties.getPublicKey());
        if (ObjectUtil.isEmpty(claims)) {
            log.warn("用户端token校验失败");
            return null;
        }
        Long userId = MapUtil.getLong(claims, Constants.GATEWAY.USER_ID);
        if (ObjectUtil.isEmpty(userId)) {
            log.warn("用户端token缺少userId");
            return null;
        }
        AuthUserInfoDTO authUserInfoDTO = BeanUtil.toBean(claims, AuthUserInfoDTO.class);
        authUserInfoDTO.setUserId(userId);
        return authUserInfoDTO;
    }

    @Override
    public Boolean auth(String token, AuthUserInfoDTO authUserInfoDTO, String path) {
        // 用户端不需要校验权限，直接放行
        return true;
    }

    @Override
    public String tokenHeaderName() {
        return Constants.GATEWAY.ACCESS_TOKEN;
    }
}
