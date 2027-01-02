package com.itheima.ms.transport.repository.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.itheima.chaincloud.common.util.PageResponse;
import com.itheima.chaincloud.domain.transport.domain.TransportLineNodeDTO;
import com.itheima.chaincloud.domain.transport.domain.TransportLineSearchDTO;
import com.itheima.ms.transport.entity.line.TransportLine;
import com.itheima.ms.transport.entity.node.AgencyEntity;
import com.itheima.ms.transport.entity.node.BaseEntity;
import com.itheima.ms.transport.repository.TransportLineRepository;
import com.itheima.ms.transport.utils.TransportLineUtils;
import lombok.RequiredArgsConstructor;
import org.neo4j.driver.Record;
import org.neo4j.driver.types.Relationship;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.data.neo4j.core.schema.Node;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 运输路线 Neo4j 自定义 Cypher 实现
 */
@Repository
@RequiredArgsConstructor
public class TransportLineRepositoryImpl implements TransportLineRepository {

    private static final int DEFAULT_DEPTH = 10;
    private static final int DEFAULT_PAGE = 1;
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final String LINE_REL_TYPES = "IN_LINE|OUT_LINE";

    private final Neo4jClient neo4jClient;

    @Override
    public TransportLineNodeDTO findShortestPath(AgencyEntity start, AgencyEntity end) {
        return this.findShortestPath(start, end, DEFAULT_DEPTH);
    }

    @Override
    public TransportLineNodeDTO findShortestPath(AgencyEntity start, AgencyEntity end, int depth) {
        if (start == null || end == null || start.getBid() == null || end.getBid() == null) {
            return null;
        }
        String label = getNodeLabel(AgencyEntity.class);
        int queryDepth = depth > 0 ? depth : DEFAULT_DEPTH;
        String cypher = StrUtil.format(
                "MATCH path = shortestPath((n:{})-[*..{}]->(m:{})) " +
                        "WHERE n.bid = $startId AND m.bid = $endId " +
                        "RETURN path",
                label, queryDepth, label);
        return this.neo4jClient.query(cypher)
                .bind(start.getBid()).to("startId")
                .bind(end.getBid()).to("endId")
                .fetchAs(TransportLineNodeDTO.class)
                .mappedBy((typeSystem, record) -> TransportLineUtils.convert(record.get("path").asPath()))
                .one()
                .orElse(null);
    }

    @Override
    public TransportLineNodeDTO findLowestPath(AgencyEntity start, AgencyEntity end) {
        return this.findLowestPath(start, end, DEFAULT_DEPTH);
    }

    @Override
    public TransportLineNodeDTO findLowestPath(AgencyEntity start, AgencyEntity end, int depth) {
        List<TransportLineNodeDTO> pathList = this.findPathList(start, end, depth, 1);
        return CollUtil.isEmpty(pathList) ? null : pathList.get(0);
    }

    @Override
    public List<TransportLineNodeDTO> findPathList(AgencyEntity start, AgencyEntity end, int depth, int limit) {
        if (start == null || end == null || start.getBid() == null || end.getBid() == null) {
            return Collections.emptyList();
        }
        String label = getNodeLabel(AgencyEntity.class);
        int queryDepth = depth > 0 ? depth : DEFAULT_DEPTH;
        int queryLimit = limit > 0 ? limit : 1;
        String cypher = StrUtil.format(
                "MATCH path = (n:{})-[*..{}]->(m:{}) " +
                        "WHERE n.bid = $startId AND m.bid = $endId " +
                        "UNWIND relationships(path) AS r " +
                        "WITH sum(r.cost) AS cost, path " +
                        "RETURN path ORDER BY cost ASC, LENGTH(path) ASC LIMIT $limit",
                label, queryDepth, label);
        return new ArrayList<>(this.neo4jClient.query(cypher)
                .bind(start.getBid()).to("startId")
                .bind(end.getBid()).to("endId")
                .bind(queryLimit).to("limit")
                .fetchAs(TransportLineNodeDTO.class)
                .mappedBy((typeSystem, record) -> TransportLineUtils.convert(record.get("path").asPath()))
                .all());
    }

    @Override
    public Long queryCount(BaseEntity firstNode, BaseEntity secondNode) {
        if (firstNode == null || secondNode == null || firstNode.getBid() == null || secondNode.getBid() == null) {
            return 0L;
        }
        String firstLabel = getNodeLabel(firstNode.getClass());
        String secondLabel = getNodeLabel(secondNode.getClass());
        // 双向校验，任意方向已存在路线即视为重复
        String cypher = StrUtil.format(
                "MATCH (m:{})-[r:{}]-(n:{}) " +
                        "WHERE m.bid = $firstBid AND n.bid = $secondBid " +
                        "RETURN count(r) AS c",
                firstLabel, LINE_REL_TYPES, secondLabel);
        return this.neo4jClient.query(cypher)
                .bind(firstNode.getBid()).to("firstBid")
                .bind(secondNode.getBid()).to("secondBid")
                .fetchAs(Long.class)
                .one()
                .orElse(0L);
    }

    @Override
    public Long create(BaseEntity firstNode, BaseEntity secondNode, TransportLine transportLine) {
        if (firstNode == null || secondNode == null || transportLine == null) {
            return 0L;
        }
        String firstLabel = getNodeLabel(firstNode.getClass());
        String secondLabel = getNodeLabel(secondNode.getClass());
        // 成对创建往返路线：正向 IN_LINE，反向 OUT_LINE
        String cypher = StrUtil.format(
                "MATCH (m:{} {bid: $firstBid}), (n:{} {bid: $secondBid}) " +
                        "CREATE (m)-[r1:IN_LINE {" +
                        "number: $number, cost: $cost, type: $type, name: $name, " +
                        "distance: $distance, time: $time, created: $created, updated: $updated, " +
                        "extra: $extra, startOrganId: $startOrganId, endOrganId: $endOrganId" +
                        "}]->(n), " +
                        "(n)-[r2:OUT_LINE {" +
                        "number: $number, cost: $cost, type: $type, name: $name, " +
                        "distance: $distance, time: $time, created: $created, updated: $updated, " +
                        "extra: $extra, startOrganId: $endOrganId, endOrganId: $startOrganId" +
                        "}]->(m) " +
                        "RETURN count(r1) + count(r2) AS c",
                firstLabel, secondLabel);

        Map<String, Object> params = new HashMap<>();
        params.put("firstBid", firstNode.getBid());
        params.put("secondBid", secondNode.getBid());
        params.put("number", transportLine.getNumber());
        params.put("cost", transportLine.getCost());
        params.put("type", transportLine.getType());
        params.put("name", transportLine.getName());
        params.put("distance", transportLine.getDistance());
        params.put("time", transportLine.getTime());
        params.put("created", transportLine.getCreated());
        params.put("updated", transportLine.getUpdated());
        params.put("extra", transportLine.getExtra());
        params.put("startOrganId", transportLine.getStartOrganId());
        params.put("endOrganId", transportLine.getEndOrganId());

        return this.neo4jClient.query(cypher)
                .bindAll(params)
                .fetchAs(Long.class)
                .one()
                .orElse(0L);
    }

    @Override
    public Long update(TransportLine transportLine) {
        if (transportLine == null || transportLine.getId() == null) {
            return 0L;
        }
        String cypher = StrUtil.format(
                "MATCH ()-[r:{}]->() " +
                        "WHERE id(r) = $id " +
                        "SET r.cost = $cost, r.name = $name, r.distance = $distance, " +
                        "r.time = $time, r.extra = $extra, r.updated = $updated " +
                        "RETURN count(r) AS c",
                LINE_REL_TYPES);

        Map<String, Object> params = new HashMap<>();
        params.put("id", transportLine.getId());
        params.put("cost", transportLine.getCost());
        params.put("name", transportLine.getName());
        params.put("distance", transportLine.getDistance());
        params.put("time", transportLine.getTime());
        params.put("extra", transportLine.getExtra());
        params.put("updated", transportLine.getUpdated());

        return this.neo4jClient.query(cypher)
                .bindAll(params)
                .fetchAs(Long.class)
                .one()
                .orElse(0L);
    }

    @Override
    public Long updateCostByType(Integer type, Double unitCost, Long updated) {
        if (type == null || unitCost == null) {
            return 0L;
        }
        String cypher = StrUtil.format(
                "MATCH ()-[r:{}]->() " +
                        "WHERE r.type = $type AND r.distance IS NOT NULL " +
                        "SET r.cost = round((r.distance / 1000.0) * $unitCost * 100) / 100.0, " +
                        "r.updated = $updated " +
                        "RETURN count(r) AS c",
                LINE_REL_TYPES);
        Map<String, Object> params = new HashMap<>();
        params.put("type", type);
        params.put("unitCost", unitCost);
        params.put("updated", updated != null ? updated : System.currentTimeMillis());
        return this.neo4jClient.query(cypher)
                .bindAll(params)
                .fetchAs(Long.class)
                .one()
                .orElse(0L);
    }

    @Override
    public Long remove(Long lineId) {
        if (lineId == null) {
            return 0L;
        }
        // 单向删除指定路线关系
        String cypher = StrUtil.format(
                "MATCH ()-[r:{}]->() " +
                        "WHERE id(r) = $id " +
                        "DELETE r " +
                        "RETURN count(r) AS c",
                LINE_REL_TYPES);
        return this.neo4jClient.query(cypher)
                .bind(lineId).to("id")
                .fetchAs(Long.class)
                .one()
                .orElse(0L);
    }

    @Override
    public PageResponse<TransportLine> queryPageList(TransportLineSearchDTO transportLineSearchDTO) {
        TransportLineSearchDTO search = transportLineSearchDTO != null ? transportLineSearchDTO : new TransportLineSearchDTO();
        int page = (search.getPage() != null && search.getPage() > 0) ? search.getPage() : DEFAULT_PAGE;
        int pageSize = (search.getPageSize() != null && search.getPageSize() > 0) ? search.getPageSize() : DEFAULT_PAGE_SIZE;

        List<String> whereClauses = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();

        if (StrUtil.isNotBlank(search.getName())) {
            whereClauses.add("r.name CONTAINS $name");
            params.put("name", search.getName().trim());
        }
        if (StrUtil.isNotBlank(search.getNumber())) {
            whereClauses.add("r.number CONTAINS $number");
            params.put("number", search.getNumber().trim());
        }
        if (ObjectUtil.isNotNull(search.getStartOrganId())) {
            whereClauses.add("m.bid = $startOrganId");
            params.put("startOrganId", search.getStartOrganId());
        }
        if (ObjectUtil.isNotNull(search.getEndOrganId())) {
            whereClauses.add("n.bid = $endOrganId");
            params.put("endOrganId", search.getEndOrganId());
        }

        String whereSql = whereClauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", whereClauses);

        String countCypher = StrUtil.format(
                "MATCH (m)-[r:{}]->(n){} RETURN count(r) AS c",
                LINE_REL_TYPES, whereSql);
        long counts = this.neo4jClient.query(countCypher)
                .bindAll(params)
                .fetchAs(Long.class)
                .one()
                .orElse(0L);

        if (counts == 0L) {
            return PageResponse.of(Collections.emptyList(), page, pageSize, 0L, 0L);
        }

        long pages = (counts + pageSize - 1) / pageSize;
        long skip = (long) (page - 1) * pageSize;

        Map<String, Object> pageParams = new HashMap<>(params);
        pageParams.put("skip", skip);
        pageParams.put("limit", pageSize);

        String listCypher = StrUtil.format(
                "MATCH (m)-[r:{}]->(n){} " +
                        "RETURN id(r) AS id, r, m.bid AS startOrganId, m.name AS startOrganName, " +
                        "n.bid AS endOrganId, n.name AS endOrganName " +
                        "ORDER BY r.updated DESC, id(r) DESC " +
                        "SKIP $skip LIMIT $limit",
                LINE_REL_TYPES, whereSql);

        List<TransportLine> items = new ArrayList<>(this.neo4jClient.query(listCypher)
                .bindAll(pageParams)
                .fetchAs(TransportLine.class)
                .mappedBy((typeSystem, record) -> toTransportLine(record))
                .all());

        return PageResponse.of(items, page, pageSize, pages, counts);
    }

    @Override
    public List<TransportLine> queryByIds(Long... ids) {
        if (ArrayUtil.isEmpty(ids)) {
            return Collections.emptyList();
        }
        String cypher = StrUtil.format(
                "MATCH (m)-[r:{}]->(n) " +
                        "WHERE id(r) IN $ids " +
                        "RETURN id(r) AS id, r, m.bid AS startOrganId, m.name AS startOrganName, " +
                        "n.bid AS endOrganId, n.name AS endOrganName",
                LINE_REL_TYPES);
        return new ArrayList<>(this.neo4jClient.query(cypher)
                .bind(Arrays.asList(ids)).to("ids")
                .fetchAs(TransportLine.class)
                .mappedBy((typeSystem, record) -> toTransportLine(record))
                .all());
    }

    @Override
    public TransportLine queryById(Long id) {
        if (id == null) {
            return null;
        }
        String cypher = StrUtil.format(
                "MATCH (m)-[r:{}]->(n) " +
                        "WHERE id(r) = $id " +
                        "RETURN id(r) AS id, r, m.bid AS startOrganId, m.name AS startOrganName, " +
                        "n.bid AS endOrganId, n.name AS endOrganName " +
                        "LIMIT 1",
                LINE_REL_TYPES);
        return this.neo4jClient.query(cypher)
                .bind(id).to("id")
                .fetchAs(TransportLine.class)
                .mappedBy((typeSystem, record) -> toTransportLine(record))
                .one()
                .orElse(null);
    }

    TransportLine toTransportLine(Record record) {
        Relationship relationship = record.get("r").asRelationship();
        Map<String, Object> map = relationship.asMap();
        TransportLine transportLine = BeanUtil.toBeanIgnoreError(map, TransportLine.class);
        transportLine.setId(record.get("id").asLong());
        if (!record.get("startOrganId").isNull()) {
            transportLine.setStartOrganId(record.get("startOrganId").asLong());
        }
        if (!record.get("startOrganName").isNull()) {
            transportLine.setStartOrganName(record.get("startOrganName").asString());
        }
        if (!record.get("endOrganId").isNull()) {
            transportLine.setEndOrganId(record.get("endOrganId").asLong());
        }
        if (!record.get("endOrganName").isNull()) {
            transportLine.setEndOrganName(record.get("endOrganName").asString());
        }
        return transportLine;
    }

    private String getNodeLabel(Class<? extends BaseEntity> clazz) {
        Node annotation = clazz.getAnnotation(Node.class);
        if (annotation != null && annotation.value().length > 0) {
            return annotation.value()[0];
        }
        return clazz.getSimpleName();
    }
}
