package com.itheima.ms.transport.repository.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.itheima.chaincloud.domain.transport.domain.OrganDTO;
import com.itheima.ms.transport.enums.OrganTypeEnum;
import com.itheima.ms.transport.repository.OrganRepository;
import lombok.RequiredArgsConstructor;
import org.neo4j.driver.types.Node;
import org.neo4j.driver.types.Point;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 通用机构 Neo4j 查询实现（覆盖 OLT、TLT、AGENCY 三类节点，统一按 bid 操作）
 */
@Repository
@RequiredArgsConstructor
public class OrganRepositoryImpl implements OrganRepository {

    private static final String ORGAN_LABEL_FILTER = "(n:OLT OR n:TLT OR n:AGENCY)";

    private final Neo4jClient neo4jClient;

    @Override
    public OrganDTO findByBid(Long bid) {
        if (bid == null) {
            return null;
        }
        String cypher = "MATCH (n) WHERE " + ORGAN_LABEL_FILTER + " AND n.bid = $bid RETURN n LIMIT 1";
        return this.neo4jClient.query(cypher)
                .bind(bid).to("bid")
                .fetchAs(OrganDTO.class)
                .mappedBy((typeSystem, record) -> toOrganDTO(record.get("n").asNode()))
                .one()
                .orElse(null);
    }

    @Override
    public List<OrganDTO> findByBids(List<Long> bids) {
        if (CollUtil.isEmpty(bids)) {
            return Collections.emptyList();
        }
        String cypher = "MATCH (n) WHERE " + ORGAN_LABEL_FILTER + " AND n.bid IN $bids RETURN n";
        return new ArrayList<>(this.neo4jClient.query(cypher)
                .bind(bids).to("bids")
                .fetchAs(OrganDTO.class)
                .mappedBy((typeSystem, record) -> toOrganDTO(record.get("n").asNode()))
                .all());
    }

    @Override
    public List<OrganDTO> findAll(String name) {
        if (StrUtil.isBlank(name)) {
            String cypher = "MATCH (n) WHERE " + ORGAN_LABEL_FILTER + " RETURN n";
            return new ArrayList<>(this.neo4jClient.query(cypher)
                    .fetchAs(OrganDTO.class)
                    .mappedBy((typeSystem, record) -> toOrganDTO(record.get("n").asNode()))
                    .all());
        }
        String cypher = "MATCH (n) WHERE " + ORGAN_LABEL_FILTER + " AND n.name CONTAINS $name RETURN n";
        return new ArrayList<>(this.neo4jClient.query(cypher)
                .bind(name.trim()).to("name")
                .fetchAs(OrganDTO.class)
                .mappedBy((typeSystem, record) -> toOrganDTO(record.get("n").asNode()))
                .all());
    }

    OrganDTO toOrganDTO(Node node) {
        Map<String, Object> map = node.asMap();
        OrganDTO organDTO = BeanUtil.toBeanIgnoreError(map, OrganDTO.class);
        if (map.containsKey("bid")) {
            organDTO.setId(Convert.toLong(map.get("bid")));
        }

        for (String label : node.labels()) {
            try {
                OrganTypeEnum organTypeEnum = OrganTypeEnum.valueOf(label);
                organDTO.setType(organTypeEnum.getCode());
                break;
            } catch (IllegalArgumentException ignored) {
                // 跳过非三类机构标签
            }
        }

        Object location = map.get("location");
        if (location instanceof Point) {
            Point point = (Point) location;
            organDTO.setLongitude(point.x());
            organDTO.setLatitude(point.y());
        } else if (ObjectUtil.isNotEmpty(location)) {
            organDTO.setLongitude(BeanUtil.getProperty(location, "x"));
            organDTO.setLatitude(BeanUtil.getProperty(location, "y"));
        }
        return organDTO;
    }
}
