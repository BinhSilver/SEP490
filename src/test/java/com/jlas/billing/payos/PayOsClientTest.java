package com.jlas.billing.payos;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jlas.billing.config.PayOsProperties;
import com.jlas.common.exception.ApiException;
import com.jlas.common.exception.ErrorCode;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class PayOsClientTest {
    private static final String BASE = "https://payos.test";
    private final PayOsProperties properties = new PayOsProperties("cid", "key", "checksum", BASE, "http://app", 15, 3);
    private final PayOsClient client = new PayOsClient(properties);
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo((RestTemplate) ReflectionTestUtils.getField(client, "http")).build();
    private final ObjectMapper json = new ObjectMapper();

    private String signedResponse(Map<String, Object> data) throws Exception {
        var sorted = new TreeMap<>(data);
        var text = new StringBuilder();
        sorted.forEach((k, v) -> text.append(text.isEmpty() ? "" : "&").append(k).append('=').append(v == null ? "" : v));
        return json.writeValueAsString(Map.of("code", "00", "desc", "success", "data", data,
                "signature", client.sign(text.toString())));
    }

    private static void assertGatewayError(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EXTERNAL_SERVICE_ERROR));
    }

    @Test void signatureIsHmacSha256OverSortedFields() throws Exception {
        assertThat(client.sign("a=1")).hasSize(64).isEqualTo(client.sign("a=1")).isNotEqualTo(client.sign("a=2"));
        var data = json.readTree("{\"b\":\"2\",\"a\":null}");
        assertThat(client.verify(data, client.sign("a=&b=2"))).isTrue();
        assertThat(client.verify(data, client.sign("b=2&a="))).isFalse();
        assertThat(client.verify(data, " ")).isFalse();
        assertThat(client.verify(json.readTree("[1]"), "x")).isFalse();
    }

    @Test void createSendsSignedRequestAndChecksSignedReply() throws Exception {
        server.expect(requestTo(BASE + "/v2/payment-requests")).andExpect(method(HttpMethod.POST))
                .andExpect(header("x-client-id", "cid")).andExpect(header("x-api-key", "key"))
                .andExpect(jsonPath("$.signature").value(client.sign(
                        "amount=99000&cancelUrl=http://c&description=JLAS1&orderCode=1001&returnUrl=http://r")))
                .andRespond(withSuccess(signedResponse(Map.of("orderCode", 1001, "amount", 99000,
                        "paymentLinkId", "pl1", "checkoutUrl", "https://pay/1", "qrCode", "qr", "status", "PENDING")),
                        MediaType.APPLICATION_JSON));
        var link = client.create(1001, 99000, "JLAS1", "http://r", "http://c", 1_800_000_000L);
        assertThat(link.checkoutUrl()).isEqualTo("https://pay/1");
        assertThat(link.status()).isEqualTo("PENDING");
        server.verify();
    }

    @Test void createRejectsForgedOrMismatchedReplies() throws Exception {
        server.expect(requestTo(BASE + "/v2/payment-requests")).andRespond(withSuccess(json.writeValueAsString(Map.of(
                "code", "00", "data", Map.of("orderCode", 1001, "amount", 99000), "signature", "forged")), MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/v2/payment-requests")).andRespond(withSuccess(
                signedResponse(Map.of("orderCode", 1001, "amount", 1)), MediaType.APPLICATION_JSON));
        assertGatewayError(() -> client.create(1001, 99000, "d", "r", "c", 0));
        assertGatewayError(() -> client.create(1001, 99000, "d", "r", "c", 0));
    }

    @Test void fetchReadsPaymentAndFirstTransactionReference() throws Exception {
        server.expect(requestTo(BASE + "/v2/payment-requests/1001")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json.writeValueAsString(Map.of("code", "00", "data", Map.of("orderCode", 1001,
                        "amount", 99000, "amountPaid", 99000, "status", "PAID",
                        "transactions", java.util.List.of(Map.of("reference", "FT123"))))), MediaType.APPLICATION_JSON));
        var payment = client.fetch(1001);
        assertThat(payment.status()).isEqualTo("PAID");
        assertThat(payment.reference()).isEqualTo("FT123");
    }

    @Test void gatewayFailuresBecomeExternalServiceErrors() throws Exception {
        server.expect(requestTo(BASE + "/v2/payment-requests/1")).andRespond(withServerError());
        server.expect(requestTo(BASE + "/v2/payment-requests/2")).andRespond(withSuccess(
                "{\"code\":\"231\",\"desc\":\"order exists\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/v2/payment-requests/3")).andRespond(withSuccess(
                "{\"code\":\"00\",\"data\":{\"orderCode\":4}}", MediaType.APPLICATION_JSON));
        assertGatewayError(() -> client.fetch(1));
        assertGatewayError(() -> client.fetch(2));
        assertGatewayError(() -> client.fetch(3));
    }

    @Test void unconfiguredGatewayIsUnavailable() {
        var unconfigured = new PayOsClient(new PayOsProperties("", "", "", BASE, "http://app", 15, 3));
        assertThatThrownBy(() -> unconfigured.cancel(1, "x")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE));
    }
}
