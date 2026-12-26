package com.itheima.ms.carriage.handler;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.itheima.chaincloud.api.base.common.AreaFeign;
import com.itheima.chaincloud.common.util.ObjectUtil;
import com.itheima.chaincloud.domain.base.basic.AreaDTO;
import com.itheima.chaincloud.domain.carriage.constant.CarriageConstant;
import com.itheima.chaincloud.domain.carriage.domain.WaybillDTO;
import com.itheima.chaincloud.domain.carriage.enums.EconomicRegionEnum;
import com.itheima.ms.carriage.entity.CarriageEntity;
import com.itheima.ms.carriage.service.CarriageService;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;

/**
 * 经济区互寄运费模板处理器
 */
@Order(300)
@Component
public class EconomicZoneChainHandler extends AbstractCarriageChainHandler {

    @Resource
    private CarriageService carriageService;

    @Resource
    private AreaFeign areaFeign;

    @Override
    public CarriageEntity doHandler(WaybillDTO waybillDTO) {
        CarriageEntity carriageEntity = null;
        AreaDTO receiverArea = this.areaFeign.get(waybillDTO.getReceiverCityId());
        AreaDTO senderArea = this.areaFeign.get(waybillDTO.getSenderCityId());
        if (ObjectUtil.isAllNotEmpty(receiverArea, senderArea)
                && ObjectUtil.isAllNotEmpty(receiverArea.getParentId(), senderArea.getParentId())) {
            Long receiverProvinceId = receiverArea.getParentId();
            Long senderProvinceId = senderArea.getParentId();
            EconomicRegionEnum matchedRegion = findEconomicRegion(receiverProvinceId, senderProvinceId);
            if (matchedRegion != null) {
                LambdaQueryWrapper<CarriageEntity> queryWrapper = Wrappers.<CarriageEntity>lambdaQuery()
                        .eq(CarriageEntity::getTemplateType, CarriageConstant.ECONOMIC_ZONE)
                        .eq(CarriageEntity::getTransportType, CarriageConstant.REGULAR_FAST);
                List<CarriageEntity> list = this.carriageService.list(queryWrapper);
                if (CollUtil.isNotEmpty(list)) {
                    String regionCode = matchedRegion.getCode();
                    carriageEntity = list.stream()
                            .filter(entity -> StrUtil.split(entity.getAssociatedCity(), ',').contains(regionCode))
                            .findFirst()
                            .orElse(null);
                }
            }
        }
        // 未命中经济区或未配置对应经济区模板时，自动流转到跨省寄模板
        return doNextHandler(waybillDTO, carriageEntity);
    }

    private EconomicRegionEnum findEconomicRegion(Long receiverProvinceId, Long senderProvinceId) {
        for (EconomicRegionEnum regionEnum : EconomicRegionEnum.values()) {
            Long[] provinceIds = regionEnum.getValue();
            if (ArrayUtil.contains(provinceIds, receiverProvinceId)
                    && ArrayUtil.contains(provinceIds, senderProvinceId)) {
                return regionEnum;
            }
        }
        return null;
    }
}
