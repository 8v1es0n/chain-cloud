package com.itheima.chaincloud.api.aigc;

import com.itheima.chaincloud.domain.aigc.domain.ComputeCarriageResponse;
import com.itheima.chaincloud.domain.aigc.domain.OrganTypeResponse;
import com.itheima.chaincloud.domain.aigc.domain.ParcelItemCheckResponse;
import com.itheima.chaincloud.domain.aigc.domain.RiskLoginResponse;
import com.itheima.chaincloud.domain.aigc.domain.RiskRefreshTokenResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import springfox.documentation.annotations.ApiIgnore;

@ApiIgnore
@FeignClient(name = "chain-cloud-ms-aigc", contextId = "AIGC", path = "/aigc")
public interface AIGCFeign {

    /**
     * 登录账号的风险评估
     *
     * @param account    评估账号
     * @param userType   用户类型，1-管理员 2-快递员 3-司机 4-用户
     * @param loginIp    登录 IP 地址
     * @param deviceInfo 设备信息
     * @return 风险评估结果
     */
    @PostMapping("/risk/login")
    RiskLoginResponse assessLoginRisk(@RequestParam("account") String account,
                                      @RequestParam("userType") Integer userType,
                                      @RequestParam("loginIp") String loginIp,
                                      @RequestParam("deviceInfo") String deviceInfo);

    /**
     * 刷新 Token 风险评估
     *
     * @param body 刷新令牌相关的登录/设备/IP 信息（JSON 字符串）
     * @return 风险评估结果
     */
    @PostMapping("/risk/refresh-token")
    RiskRefreshTokenResponse assessRefreshTokenRisk(@RequestBody String body);

    /**
     * AI 智能计算运费
     *
     * @param question 运输信息描述（如：魔都到北京2kg）
     * @return 运费计算结果
     */
    @PostMapping("/carriage/compute")
    ComputeCarriageResponse computeCarriage(@RequestParam("question") String question);

    /**
     * 包裹物品违禁检测与分类识别
     *
     * @param itemName 物品名称
     * @return 物品检测结果
     */
    @PostMapping("/parcel/check")
    ParcelItemCheckResponse checkParcelItem(@RequestParam("itemName") String itemName);

    /**
     * 机构类型识别
     *
     * @param organName 机构名称
     * @return 机构类型识别结果
     */
    @PostMapping("/organ/type")
    OrganTypeResponse identifyOrganType(@RequestParam("organName") String organName);
}
