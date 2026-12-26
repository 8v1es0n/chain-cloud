package com.itheima.ms.carriage.handler;

import cn.hutool.core.collection.CollUtil;
import com.itheima.chaincloud.common.exception.CCException;
import com.itheima.chaincloud.domain.carriage.domain.WaybillDTO;
import com.itheima.ms.carriage.entity.CarriageEntity;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.util.List;

/**
 * 运费模板查找责任链
 */
@Component
public class CarriageChainHandler {

    /**
     * 利用Spring注入同类型Bean集合，并按@Order注解排序
     */
    @Resource
    private List<AbstractCarriageChainHandler> chainHandlers;

    private AbstractCarriageChainHandler firstHandler;

    /**
     * 组装处理链
     */
    @PostConstruct
    private void constructChain() {
        if (CollUtil.isEmpty(chainHandlers)) {
            throw new CCException("not found carriage chain handler!");
        }
        firstHandler = chainHandlers.get(0);
        for (int i = 0; i < chainHandlers.size(); i++) {
            if (i == chainHandlers.size() - 1) {
                chainHandlers.get(i).setNextHandler(null);
            } else {
                chainHandlers.get(i).setNextHandler(chainHandlers.get(i + 1));
            }
        }
    }

    public CarriageEntity findCarriage(WaybillDTO waybillDTO) {
        return firstHandler.doHandler(waybillDTO);
    }
}
