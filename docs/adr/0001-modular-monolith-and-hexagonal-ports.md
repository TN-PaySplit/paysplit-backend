# ADR-0001: Modular Monolith with Hexagonal (Ports & Adapters) Boundaries

- **Status:** Accepted
- **Date:** 2026-12-04

## Context
PaySplit requires strict ACID transactions across salary deposits, rule locking, double-entry ledger postings, and idempotency records, while running on Koyeb Free Tier (512 MB RAM) and isolating external KYC/payment/email providers (`Dojah`, `Paystack`, `Resend`).

## Decision
Build `paysplit-backend` as a **Modular Monolith** organized by domain module (`auth`, `kyc`, `account`, `destination`, `split`, `ledger`, `transfer`, `transaction`, `dashboard`, `notification`, `audit`, `admin`) with **Hexagonal Ports** (`VerificationProvider`, `PaymentProvider`, `EmailProvider`) implemented exclusively under `com.paysplit.integration.*`.

## Consequences
- Single PostgreSQL transaction boundary eliminates distributed sagas for financial consistency.
- Domain modules remain 100% vendor-agnostic and testable with WireMock/mocks.
- Deploys as one memory-tuned JAR on Koyeb Free Tier.
