package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ConnectorTokenServiceTest {

    private final ConnectorTokenService service = new ConnectorTokenService();

    @Test
    void mintedTokensArePrefixedAndUnique() {
        String first = service.mintToken();
        String second = service.mintToken();

        assertThat(first).startsWith(ConnectorTokenService.TOKEN_PREFIX);
        assertThat(second).startsWith(ConnectorTokenService.TOKEN_PREFIX);
        assertThat(first).isNotEqualTo(second);
        assertThat(first.length()).isGreaterThan(40);
    }

    @Test
    void hashIsStableSha256HexAndNeverEqualsPlaintext() {
        String token = service.mintToken();
        String hash = service.hashToken(token);

        assertThat(hash).isEqualTo(service.hashToken(token));
        assertThat(hash).hasSize(64);
        assertThat(hash).doesNotContain(token);
        assertThat(service.hashToken(" " + token + " ")).isEqualTo(hash);
    }

    @Test
    void blankTokensHashToEmpty() {
        assertThat(service.hashToken(null)).isEmpty();
        assertThat(service.hashToken("  ")).isEmpty();
    }

    @Test
    void bearerExtractionPrefersAuthorizationThenConnectorHeader() {
        assertThat(ConnectorTokenService.extractBearerToken("Bearer abc", "xyz")).isEqualTo("abc");
        assertThat(ConnectorTokenService.extractBearerToken("bearer abc", null)).isEqualTo("abc");
        assertThat(ConnectorTokenService.extractBearerToken(null, "xyz")).isEqualTo("xyz");
        assertThat(ConnectorTokenService.extractBearerToken(" ", "xyz")).isEqualTo("xyz");
        assertThat(ConnectorTokenService.extractBearerToken(null, null)).isNull();
    }
}
