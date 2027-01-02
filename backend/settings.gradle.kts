/*
 * TradePilot AI - multi-module build definition.
 *
 * v1 is a modular monolith: every bounded context is its own Gradle subproject with a
 * public interface, and only the `app` module assembles them into a deployable.
 */
rootProject.name = "tradepilot-ai"

// Modules implemented in Phase 0.
include("modules:common")
include("modules:exchange-delta")
include("modules:marketdata")

// Modules reserved by the TDD (section 4); implemented in later phases.
// Phase 2: market context for decisions (ADR-0014).
include("modules:context")

include(
    "modules:analysis",
    "modules:signal",
    "modules:tracker",
    "modules:risk",
    "modules:execution",
    "modules:reconciliation",
    "modules:notification",
    "modules:user",
    "modules:journal",
    "modules:api",
)

// Phase 3a: backtests and strategy versions (ADR-0027).
include("modules:backtest")

// Strategy tools shared by every broker account (ADR-0201).
include("modules:workshop")

// Nifty 50 and Sensex suggestions on paper (ADR-0195).
include("modules:indexes")

include("app")
