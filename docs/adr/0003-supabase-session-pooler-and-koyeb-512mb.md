# ADR-0003: Supabase Supavisor Port 5432 & Koyeb 512 MB JVM Tuning

- **Status:** Accepted
- **Date:** 2026-12-04

## Context
Koyeb's free tier enforces a strict 512 MB RAM / 0.1 vCPU ceiling and IPv4 egress, while Supabase direct DB endpoints (`db.*.supabase.co`) are IPv6-only and Supavisor Transaction Mode (`:6543`) breaks Hibernate and Flyway prepared statements.

## Decision
1. Connect Spring Boot and Flyway strictly to Supabase's **Shared Session Pooler (Port `5432`)**.
2. Tune HikariCP to `maximum-pool-size: 5`, enable Java 21 Virtual Threads, use BCrypt (cost 12), and set container JVM flags `-Xms128m -Xmx256m -XX:MaxMetaspaceSize=128m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError`.

## Consequences
- Reliable Flyway migrations and JPA prepared statements over IPv4.
- Steady-state memory remains safely below Koyeb's 512 MB OOM threshold.
