package com.itheima.gateway.filter;

import cn.hutool.core.collection.CollUtil;
import com.itheima.auth.factory.AuthTemplateFactory;
import com.itheima.auth.sdk.AuthTemplate;
import com.itheima.auth.sdk.common.AuthSdkException;
import com.itheima.auth.sdk.dto.AuthUserInfoDTO;
import com.itheima.auth.sdk.service.TokenCheckService;
import com.itheima.gateway.config.MyConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Collection;
import java.util.List;

/**
 * 管理端token校验的过滤器
 */
@Slf4j
@Component
public class ManagerTokenGatewayFilterFactory extends AbstractGatewayFilterFactory<Object> implements AuthFilter {

    @Resource
    private MyConfig myConfig;

    @Resource
    private TokenCheckService tokenCheckService;

    @Value("${role.manager}")
    private List<Long> roleIds;

    @Override
    public GatewayFilter apply(Object config) {
        return new TokenGatewayFilter(this.myConfig, this);
    }

    @Override
    public AuthUserInfoDTO check(String token) {
        try {
            return this.tokenCheckService.parserToken(token);
        } catch (AuthSdkException e) {
            log.warn("管理端token校验失败: {}", e.getMessage());
        }
        return null;
    }

    @Override
    public Boolean auth(String token, AuthUserInfoDTO authUserInfo, String path) {
        if (Boolean.TRUE.equals(authUserInfo.getAdministrator())) {
            return true;
        }
        AuthTemplate authTemplate = AuthTemplateFactory.get(token);
        List<Long> userRoleIds = authTemplate.opsForRole().findRoleByUserId(authUserInfo.getUserId()).getData();
        Collection<Long> intersection = CollUtil.intersection(userRoleIds, this.roleIds);
        return CollUtil.isNotEmpty(intersection);
    }
}
