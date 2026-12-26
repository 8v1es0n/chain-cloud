package com.itheima.ms.aigc.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

/**
 * 风控功能开关配置（支持 Nacos 动态热更新）
 */
@Data
@Component
@RefreshScope
@ConfigurationProperties(prefix = "cc.risk")
public class RiskControlProperties {

    /**
     * 风控总开关（false 时所有风控直接放行）
     */
    private boolean enabled = true;

    /**
     * 登录风控开关配置
     */
    private Login login = new Login();

    /**
     * 刷新 Token 风控开关配置
     */
    private RefreshToken refreshToken = new RefreshToken();

    /**
     * 登录风控是否开启
     */
    public boolean isLoginEnabled() {
        return this.enabled && this.login.isEnabled();
    }

    /**
     * 刷新 Token 风控是否开启
     */
    public boolean isRefreshTokenEnabled() {
        return this.enabled && this.refreshToken.isEnabled();
    }

    @Data
    public static class Login {
        /**
         * 登录风控子开关（Agent 1001）
         */
        private boolean enabled = true;
    }

    @Data
    public static class RefreshToken {
        /**
         * 刷新 Token 风控子开关（Agent 1002）
         */
        private boolean enabled = true;
    }
}
