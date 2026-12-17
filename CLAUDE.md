# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Playfff ("Play Features and Functionalities with Flair") is an SRG SSR micro-service that serves extra data to the Play SRG mobile and web applications. It is a Spring Boot 2.7 backend (Java 8) bundled with an Angular 16 admin portal, deployed to Heroku.

It exposes four functional domains, each following a `Controller → Service → (JPA repository | external HTTP)` shape:

- **Recommendation** — media playlists for continuous playback / related content (`RecommendationController` → `RecommendationService`). See `docs/RECOMMENDATION.md`.
- **Deep link** — serves the `parsePlayUrl.js` scripts that convert Play web URLs to app scheme URLs (`DeepLinkController` → `DeepLinkService` / `DeepLinkReportService`). See `docs/DEEP_LINK.md`.
- **Update check / What's new** — tells apps whether an update is available and renders release notes (`UpdateController`, `WhatIsNewController` → `UpdateService`, `ReleaseNoteService`).
- **Version** — service version endpoint.

Full API reference and the list of `*` environment variables that tune behaviour live in `docs/README.md`.

## Commands

Java 8 is required (`.sdkmanrc` pins `8.332.08.1-amzn`). Maven is invoked directly (there is no `mvnw` wrapper script, only the wrapper jar under `.mvn/`).

```bash
# Run locally with an in-memory H2 DB and admin credentials
mvn spring-boot:run -Dspring-boot.run.jvmArguments="-DPFFF_PASSWORD=test -DPFFF_USER=test"

# Full build — also downloads Node v20.8.0 and builds the Angular portal into the jar
mvn package

# All tests
mvn test

# A single test class or method
mvn test -Dtest=RecommendationServiceTests
mvn test -Dtest=RecommendationServiceTests#relatedContentUsesSrfRecommendation

# Frontend dev server (from portal-app/, proxies to the backend)
cd portal-app && npm start
```

> **Some tests hit live external services.** `RecommendationIntegrationTest` and the deep link tests call the real Integration Layer with hard-coded production URNs (e.g. `urn:rts:video:9691670`). They require network access and fail when the IL is down, but only check the API contract, not live content. The `RecommendationService*` tests mock the IL with `MockRestServiceServer` and JSON fixtures from `src/test/resources`.

## Architecture notes

**All Integration Layer (IL) access goes through `IntegrationLayerRequest`.** It builds URIs against an `Environment` (`PROD`/`STAGE`/`TEST`/`MMF`, each a hostname) and unmarshals IL JSON into `ch.srg.il.domain.v2_0.*` domain objects via `SrgUnmarshaller`. Those domain classes (`Media`, `Show`, `EpisodeComposition`, `MediaList`, …) come from the external `integrationlayer-domain-objects` dependency, resolved from the custom `Pfff repository` Maven repo declared in `pom.xml` — they are not in this source tree.

**`IlUrn`** is the central value object for parsing SRG URN strings (`urn:bu:type:id` and the `swisstxt` variant). Recommendation routing keys off its business unit (`getMam()`) and media type.

**Recommendation engine selection** happens in `RecommendationService.getRecommendedUrns`, branching on `purpose` (`continuousPlayback` vs `relatedContent`) and BU. Several engines coexist:
- *Pfff RE* — built locally from the show's `EpisodeComposition` (ordering/ascending-vs-descending logic governed by `ASCENDING_EPISODES_MAX`).
- *SRF RE* — delegates to IL `mediaList/recommended`.
- *Swisstxt* — built from IL livecenter media lists.

The `SRF_RECOMMENDATION_USED` flag falls back to Pfff RE. The requested URN is prepended to the result so the response is a playable playlist. The mapping of BU/content → engine is tabulated in `docs/RECOMMENDATION.md`.

**Deep link scripts** are static JS in `src/main/resources/deeplink/v{1,2}/parsePlayUrl.js`. At runtime `DeepLinkService` injects live IL topic data into a placeholder comment, computes a SHA-1 build hash, and caches the result. `DeeplinkConfig` re-runs this (and purges old reports) on a schedule (`DEEP_LINK_REFRESH_DELAY_MS`, default 5 min).

**Persistence** is Spring Data JPA. `DatabaseConfig` selects H2 in-memory when `DATABASE_URL` is unset and PostgreSQL (Heroku-style URL) when it is. Entities: `Update`, `ReleaseNote`, `DeepLinkReport`.

**The Angular portal** (`portal-app/`) is built during `mvn package` by `frontend-maven-plugin`, copied into the jar's static resources, and served by Spring. `WebMvcConfig` adds SPA fallback to `index.html`. Admin/portal endpoints are protected by Spring Security (`AuthenticationConfig`) with a single in-memory user from `PFFF_USER` / `PFFF_PASSWORD`; the public API paths (`/api/v1/update/check`, `/api/v*/playlist/**`, `parsePlayUrl.js`, the deeplink report POST, etc.) are explicitly permitted.

## Conventions

- API versioning is in the path (`/api/v1`, `/api/v2`). V1 recommendation endpoints are `@Deprecated` but still served.
- The service version is `project.version` in `pom.xml`, bumped manually as a separate commit. Releases are cut by promoting the Heroku `playfff-dev` build to production and tagging the commit — see `docs/RELEASE_WORFLOW.md`.
