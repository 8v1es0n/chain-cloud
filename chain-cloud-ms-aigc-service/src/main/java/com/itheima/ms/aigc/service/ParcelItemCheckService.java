package com.itheima.ms.aigc.service;

import com.itheima.chaincloud.domain.aigc.domain.ParcelItemCheckResponse;

public interface ParcelItemCheckService {

    /**
     * 检测包裹物品分类及是否为违禁品
     *
     * @param itemName 物品名称
     * @return 物品检测结果
     */
    ParcelItemCheckResponse checkItem(String itemName);
}
