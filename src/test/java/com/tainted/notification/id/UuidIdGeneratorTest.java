package com.tainted.notification.id;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/** UuidIdGenerator 단위 테스트 — 매 호출마다 고유한 UUID 문자열을 반환한다. */
class UuidIdGeneratorTest {

    private final UuidIdGenerator generator = new UuidIdGenerator();

    @Test
    void newId_returnsParseableUuid() {
        String id = generator.newId();
        assertThatCode(() -> UUID.fromString(id)).doesNotThrowAnyException();
    }

    @Test
    void newId_returnsUniqueValuesAcrossCalls() {
        assertThat(generator.newId()).isNotEqualTo(generator.newId());
    }
}
