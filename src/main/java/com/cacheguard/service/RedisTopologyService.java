package com.cacheguard.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Service;

/** Read-only operational snapshot of the Redis instance used by CacheGuard. */
@Service
public class RedisTopologyService {
    private final RedisConnectionFactory connectionFactory;

    public RedisTopologyService(RedisConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public Map<String, Object> snapshot() {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            long started = System.nanoTime();
            String ping = connection.ping();
            long pingMs = (System.nanoTime() - started) / 1_000_000;
            Properties server = connection.serverCommands().info("server");
            Properties clients = connection.serverCommands().info("clients");
            Properties memory = connection.serverCommands().info("memory");
            Properties stats = connection.serverCommands().info("stats");
            Properties replication = connection.serverCommands().info("replication");
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("status", "connected");
            result.put("ping", ping);
            result.put("pingMs", pingMs);
            result.put("version", server.getProperty("redis_version", "unknown"));
            result.put("uptimeSeconds", number(server, "uptime_in_seconds"));
            result.put("role", replication.getProperty("role", "unknown"));
            result.put("connectedClients", number(clients, "connected_clients"));
            result.put("usedMemoryBytes", number(memory, "used_memory"));
            result.put("usedMemoryHuman", memory.getProperty("used_memory_human", "unknown"));
            result.put("totalConnectionsReceived", number(stats, "total_connections_received"));
            result.put("totalCommandsProcessed", number(stats, "total_commands_processed"));
            result.put("databaseKeys", connection.serverCommands().dbSize());
            return result;
        }
    }

    private long number(Properties properties, String key) {
        try { return Long.parseLong(properties.getProperty(key, "0")); }
        catch (NumberFormatException ignored) { return 0L; }
    }
}
