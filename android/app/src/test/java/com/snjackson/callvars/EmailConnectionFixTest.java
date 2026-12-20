package com.snjackson.callvars;

import org.junit.Test;

import static org.junit.Assert.*;

public class EmailConnectionFixTest {

    @Test
    public void normalizeMailHostMapsProvidersWithoutDoublingPrefixes() {
        assertEquals("imap.gmail.com", Tools.normalizeMailHost("imap.gmail.com", null, false));
        assertEquals("imap.gmail.com", Tools.normalizeMailHost("gmail.com", null, false));
        assertEquals("imap.gmail.com", Tools.normalizeMailHost("", "user@gmail.com", false));
        assertEquals("imap.gmail.com", Tools.normalizeMailHost("https://imap.gmail.com/", "", false));
        assertEquals("smtp.gmail.com", Tools.normalizeMailHost("smtp.gmail.com", null, true));
        assertEquals("smtp.gmail.com", Tools.normalizeMailHost("gmail.com", "user@gmail.com", true));
        assertEquals("imap.mail.yahoo.com", Tools.normalizeMailHost("yahoo.com", null, false));
        assertEquals("smtp.mail.yahoo.com", Tools.normalizeMailHost("yahoo.com", null, true));
        assertEquals("outlook.office365.com", Tools.normalizeMailHost("outlook.com", null, false));
        assertEquals("smtp.office365.com", Tools.normalizeMailHost("", "user@hotmail.com", true));
        assertEquals("imap.mail.me.com", Tools.normalizeMailHost("icloud.com", null, false));
        assertEquals("smtp.mail.me.com", Tools.normalizeMailHost("icloud.com", null, true));
        assertEquals("imap.example.org", Tools.normalizeMailHost("", "user@example.org", false));
    }

    @Test
    public void cleanMailPasswordStripsAllWhitespaceKinds() {
        assertEquals("abcdefghijklmnop", Tools.cleanMailPassword("abcd efgh ijkl mnop"));
        assertEquals("abcdefghijklmnop", Tools.cleanMailPassword("abcd\u00A0efgh\tijkl\nmnop "));
        assertEquals("", Tools.cleanMailPassword(null));
    }

    @Test
    public void mailErrorReportsExactServerMessageAndGmailFix() {
        Exception e = new javax.mail.AuthenticationFailedException("[AUTHENTICATIONFAILED] Invalid credentials (Failure)");
        String msg = Tools.mailError(e, "imap.gmail.com", "user@gmail.com", false);
        assertTrue(msg.contains("EMAIL_CONNECTION_FAILED"));
        assertTrue(msg.contains("Invalid credentials"));
        assertTrue(msg.contains("App Password"));
        String host = Tools.mailError(new java.net.UnknownHostException("imap.imap.example.org"), "imap.example.org", "u@example.org", false);
        assertTrue(host.contains("imap.example.org"));
    }
}
