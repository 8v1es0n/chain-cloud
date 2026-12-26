package com.itheima.ms.carriage.handler;

import com.itheima.chaincloud.api.base.common.AreaFeign;
import com.itheima.chaincloud.common.util.ObjectUtil;
import com.itheima.chaincloud.domain.base.basic.AreaDTO;
import com.itheima.chaincloud.domain.carriage.constant.CarriageConstant;
import com.itheima.chaincloud.domain.carriage.domain.WaybillDTO;
import com.itheima.ms.carriage.entity.CarriageEntity;
import com.itheima.ms.carriage.service.CarriageService;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 省内寄运费模板处理器
 */
@Order(200)
@Component
public class SameProvinceChainHandler extends AbstractCarriageChainHandler {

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
                && ObjectUtil.isAllNotEmpty(receiverArea.getParentId(), senderArea.getParentId())
                && ObjectUtil.equals(receiverArea.getParentId(), senderArea.getParentId())) {
            // 省内寄
            carriageEntity = this.carriageService.findByTemplateType(CarriageConstant.SAME_PROVINCE);
        }
        return doNextHandler(waybillDTO, carriageEntity);
    }
}
