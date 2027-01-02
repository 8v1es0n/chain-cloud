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
     * AI 算运费开关配置
     */
    private Carriage carriage = new Carriage();

    /**
     * 包裹物品检测开关配置
     */
    private ParcelItemCheck parcelItemCheck = new ParcelItemCheck();

    /**
     * 机构类型识别开关配置
     */
    private OrganType organType = new OrganType();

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

    /**
     * AI 算运费是否开启
     */
    public boolean isCarriageEnabled() {
        return this.enabled && this.carriage.isEnabled();
    }

    /**
     * 包裹物品检测是否开启
     */
    public boolean isParcelItemCheckEnabled() {
        return this.enabled && this.parcelItemCheck.isEnabled();
    }

    /**
     * 机构类型识别是否开启
     */
    public boolean isOrganTypeEnabled() {
        return this.enabled && this.organType.isEnabled();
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

    @Data
    public static class Carriage {
        /**
         * AI 算运费子开关（Agent 1003）
         */
        private boolean enabled = true;
    }

    @Data
    public static class ParcelItemCheck {
        /**
         * 包裹物品检测子开关（Agent 1004）
         */
        private boolean enabled = true;
    }

    @Data
    public static class OrganType {
        /**
         * 机构类型识别子开关（Agent 1005）
         */
        private boolean enabled = true;
    }
}
