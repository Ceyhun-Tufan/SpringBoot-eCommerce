package com.jei.ecommerce.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

  private final CorrelationIdFilter filter = new CorrelationIdFilter();

  @Test
  void propagatesValidIncomingRequestIdAndClearsMdcAfterRequest() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
    request.addHeader(CorrelationIdFilter.REQUEST_ID_HEADER, "req-abc-123");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicReference<String> mdcInsideChain = new AtomicReference<>();

    FilterChain chain = (req, res) -> mdcInsideChain.set(MDC.get(CorrelationIdFilter.MDC_KEY));
    filter.doFilter(request, response, chain);

    assertThat(mdcInsideChain.get()).isEqualTo("req-abc-123");
    assertThat(response.getHeader(CorrelationIdFilter.REQUEST_ID_HEADER)).isEqualTo("req-abc-123");
    assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
  }

  @Test
  void generatesFreshRequestIdWhenHeaderMissingOrUnsafe() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
    request.addHeader(CorrelationIdFilter.REQUEST_ID_HEADER, "bad\nheader injection");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, (req, res) -> {});

    String generated = response.getHeader(CorrelationIdFilter.REQUEST_ID_HEADER);
    assertThat(generated).isNotBlank().doesNotContain("\n").hasSize(36);
  }
}
