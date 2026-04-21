package com.viewer.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuditMaskTest {

    @Test
    void nullIsPassedThrough() {
        assertNull(AuditMask.mask(null));
    }

    @Test
    void passwordHashValueMasked() {
        String out = AuditMask.mask("{\"password_hash\":\"$2a$12$abcdefghij\"}");
        assertTrue(out.contains("\"***MASKED***\""));
        assertFalse(out.contains("$2a$12$abcdefghij"));
    }

    @Test
    void passwordHashCamelCaseAlsoMasked() {
        String out = AuditMask.mask("{\"passwordHash\":\"secret\"}");
        assertTrue(out.contains("***MASKED***"));
        assertFalse(out.contains("secret"));
    }

    @Test
    void plainPasswordFieldMasked() {
        String out = AuditMask.mask("{\"password\":\"letmein\"}");
        assertFalse(out.contains("letmein"));
    }

    @Test
    void tokenAndTokenHashMasked() {
        String out = AuditMask.mask("{\"token\":\"abc\",\"token_hash\":\"xyz\"}");
        assertFalse(out.contains("abc"));
        assertFalse(out.contains("xyz"));
    }

    @Test
    void sessionTokenCamelCaseMasked() {
        String out = AuditMask.mask("{\"sessionToken\":\"raw-token\"}");
        assertFalse(out.contains("raw-token"));
    }

    @Test
    void ordinaryFieldsAreUntouched() {
        String out = AuditMask.mask("{\"username\":\"alice\",\"role\":\"ADMIN\"}");
        assertTrue(out.contains("alice"));
        assertTrue(out.contains("ADMIN"));
    }
}
