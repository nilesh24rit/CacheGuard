package com.cacheguard.service;

import java.util.Map;
import org.springframework.stereotype.Service;

/** Local-only credential check used by the login demonstration. */
@Service
public class DemoAuthenticationService {

    private static final Map<String, String> DEMO_CREDENTIALS = Map.of(
            "admin", "secret",
            "alice", "password123",
            "bob", "letmein"
    );

    public boolean authenticate(String username, String password) {
        String expected = DEMO_CREDENTIALS.get(username);
        return expected != null && expected.equals(password);
    }
}
