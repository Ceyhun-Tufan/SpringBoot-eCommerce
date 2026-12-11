package com.jei.ecommerce.catalog.internal.repositories;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Parameterized PostgreSQL Full-Text Search (tsvector + GIN) and keyset cursor pagination query
 * repository. Returns ordered product IDs so SKUs can be batch-loaded in a single query without N+1
 * overhead.
 */
@Repository
@RequiredArgsConstructor
public class ProductSearchRepository {

  private final NamedParameterJdbcTemplate jdbcTemplate;

  public List<ProductSearchHit> searchActiveProducts(SearchCriteria criteria) {
    boolean hasQuery = criteria.query() != null && !criteria.query().isBlank();
    MapSqlParameterSource params = new MapSqlParameterSource();

    StringBuilder sql = new StringBuilder();
    if (hasQuery) {
      sql.append(
          """
          SELECT p.id, p.created_at,
                 ts_rank_cd(p.search_vector, websearch_to_tsquery('english', :query))::double precision AS rank_score
          FROM products p
          WHERE p.status = 'ACTIVE'
            AND p.search_vector @@ websearch_to_tsquery('english', :query)
          """);
      params.addValue("query", criteria.query().trim());
    } else {
      sql.append(
          """
          SELECT p.id, p.created_at, 0.0::double precision AS rank_score
          FROM products p
          WHERE p.status = 'ACTIVE'
          """);
    }

    if (criteria.categoryId() != null) {
      sql.append(" AND p.category_id = :categoryId");
      params.addValue("categoryId", criteria.categoryId());
    }

    if (criteria.minPriceMinor() != null || criteria.maxPriceMinor() != null) {
      sql.append(" AND EXISTS (SELECT 1 FROM skus s WHERE s.product_id = p.id AND s.active = TRUE");
      if (criteria.minPriceMinor() != null) {
        sql.append(" AND s.price_minor >= :minPrice");
        params.addValue("minPrice", criteria.minPriceMinor());
      }
      if (criteria.maxPriceMinor() != null) {
        sql.append(" AND s.price_minor <= :maxPrice");
        params.addValue("maxPrice", criteria.maxPriceMinor());
      }
      sql.append(")");
    }

    if (criteria.cursor() != null) {
      if (hasQuery) {
        sql.append(
            """
             AND (
               ts_rank_cd(p.search_vector, websearch_to_tsquery('english', :query))::double precision < :cursorRank
               OR (
                 ts_rank_cd(p.search_vector, websearch_to_tsquery('english', :query))::double precision = :cursorRank
                 AND (p.created_at, p.id) < (:cursorCreatedAt, :cursorId)
               )
             )
            """);
        params.addValue("cursorRank", criteria.cursor().rank());
      } else {
        sql.append(" AND (p.created_at, p.id) < (:cursorCreatedAt, :cursorId)");
      }
      params.addValue("cursorCreatedAt", Timestamp.from(criteria.cursor().createdAt()));
      params.addValue("cursorId", criteria.cursor().id());
    }

    if (hasQuery) {
      sql.append(" ORDER BY rank_score DESC, p.created_at DESC, p.id DESC");
    } else {
      sql.append(" ORDER BY p.created_at DESC, p.id DESC");
    }

    sql.append(" LIMIT :fetchLimit");
    params.addValue("fetchLimit", criteria.limit() + 1);

    return jdbcTemplate.query(
        sql.toString(),
        params,
        (rs, rowNum) ->
            new ProductSearchHit(
                rs.getObject("id", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                rs.getDouble("rank_score")));
  }

  public record SearchCursor(double rank, Instant createdAt, UUID id) {}

  public record SearchCriteria(
      String query,
      UUID categoryId,
      Long minPriceMinor,
      Long maxPriceMinor,
      SearchCursor cursor,
      int limit) {}

  public record ProductSearchHit(UUID id, Instant createdAt, double rank) {}
}
