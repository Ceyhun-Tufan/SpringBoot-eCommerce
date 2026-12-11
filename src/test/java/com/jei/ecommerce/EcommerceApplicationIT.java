package com.jei.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jei.ecommerce.support.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class EcommerceApplicationIT extends BaseIntegrationTest {

  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private StringRedisTemplate redisTemplate;
  @Autowired private MockMvc mockMvc;

  @Test
  void contextStartsWithPostgresFlywayAndRedis() throws Exception {
    Integer tablesCount =
        jdbcTemplate.queryForObject(
            """
            SELECT count(*)
            FROM information_schema.tables
            WHERE table_schema = 'public'
              AND table_name IN ('event_publication', 'idempotency_keys')
            """,
            Integer.class);
    assertThat(tablesCount).isEqualTo(2);

    String pong = redisTemplate.getConnectionFactory().getConnection().ping();
    assertThat(pong).isEqualTo("PONG");

    mockMvc
        .perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }
}
