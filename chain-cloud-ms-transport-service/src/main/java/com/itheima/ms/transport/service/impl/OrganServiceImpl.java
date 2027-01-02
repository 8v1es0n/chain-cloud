package com.itheima.ms.transport.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.tree.Tree;
import cn.hutool.core.lang.tree.TreeUtil;
import cn.hutool.core.util.ObjectUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itheima.chaincloud.common.exception.CCException;
import com.itheima.chaincloud.domain.transport.domain.OrganDTO;
import com.itheima.ms.transport.enums.ExceptionEnum;
import com.itheima.ms.transport.repository.OrganRepository;
import com.itheima.ms.transport.service.OrganService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 机构服务实现
 */
@Service
@RequiredArgsConstructor
public class OrganServiceImpl implements OrganService {

    private static final Long ROOT_PARENT_ID = 0L;

    private final OrganRepository organRepository;
    private final ObjectMapper objectMapper;

    @Override
    public OrganDTO findByBid(Long bid) {
        OrganDTO organDTO = this.organRepository.findByBid(bid);
        if (ObjectUtil.isEmpty(organDTO)) {
            throw new CCException(ExceptionEnum.ORGAN_NOT_FOUND);
        }
        return organDTO;
    }

    @Override
    public List<OrganDTO> findByBids(List<Long> bids) {
        if (CollUtil.isEmpty(bids)) {
            return Collections.emptyList();
        }
        return this.organRepository.findByBids(bids);
    }

    @Override
    public List<OrganDTO> findAll(String name) {
        return this.organRepository.findAll(name);
    }

    @Override
    public String findAllTree() {
        List<OrganDTO> organList = this.organRepository.findAll(null);
        if (CollUtil.isEmpty(organList)) {
            return "[]";
        }
        List<Tree<Long>> treeNodes = TreeUtil.build(organList, ROOT_PARENT_ID, (organDTO, tree) -> {
            tree.setId(organDTO.getId());
            tree.setParentId(organDTO.getParentId());
            tree.putAll(BeanUtil.beanToMap(organDTO, false, true));
            tree.remove("bid");
        });
        try {
            return this.objectMapper.writeValueAsString(treeNodes);
        } catch (JsonProcessingException e) {
            throw new CCException("序列化机构树失败", e);
        }
    }
}
