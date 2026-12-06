# CommerceX Documentation

Central documentation for the CommerceX platform: architecture, engineering standards that
apply to **every** service, and the documentation of each service.

> **Current state:** one service exists — `ms-user`. All other services in the
> [service catalog](architecture/service-catalog.md) are planned and have no code.

## Structure

```text
docs/
├── README.md                          this index
├── architecture/                      project-wide architecture
│   ├── system-overview.md             what CommerceX is, current state vs. plans, principles
│   ├── architecture-decisions.md      ADRs: decisions, status, reasoning; open questions
│   └── service-catalog.md             all services, status, ownership
├── standards/                         rules for all services
│   ├── engineering-standards.md       start here: status labels, service architecture,
│   │                                  security, Docker/config, new-service checklist
│   ├── coding-conventions.md          Java, Spring, packages, naming, Lombok
│   ├── api-standards.md               REST: URLs, methods, status codes, DTOs, pagination
│   ├── database-standards.md          PostgreSQL, entities, Liquibase, transactions
│   ├── error-handling-standards.md    exceptions, error format, logging
│   ├── testing-standards.md           unit, web-layer, integration tests
│   └── git-and-ci-standards.md        branches, commits, PRs, CI workflows, quality
│                                      gates, security scans, branch protection
└── services/
    └── ms-user/                       documentation of the ms-user service
```

## Confluence

The documentation is also published in Confluence:
[CommerceX Documentation](https://javadnazirli24.atlassian.net/wiki/spaces/SD/overview).
**This `docs/` folder is the source of truth**; the Confluence pages are updated from it
and do not sync automatically.

Project-wide documents and each service's documents are kept apart there. Every section
has an English folder with these documents and an Azerbaijani folder with plain-language
explanations of them. Each service also has a **Kod izahı** ("code explained") folder:
one Azerbaijani page per source, test, configuration, build, Docker and Git file,
explaining every annotation, keyword and setting in it, what would break without it and
which alternatives exist:

| Section | English | Azərbaycanca | Kod izahı |
|---|---|---|---|
| CommerceX (architecture, standards) | [CommerceX · English](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/98522) | [CommerceX · Azərbaycanca](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/197209) | — |
| `ms-user` | [ms-user · English](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/197343) | [ms-user · Azərbaycanca](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/197215) | [ms-user · Kod izahı](https://javadnazirli24.atlassian.net/wiki/spaces/SD/folder/197637) |

A new service gets the same layout under **Services**: a folder named after the service
with a `<service> · English`, a `<service> · Azərbaycanca` and a `<service> · Kod izahı`
folder. The Kod izahı folder starts with a *Buradan başla* (start here) page and has one
subfolder per topic; when a file changes, its page is updated too.

## Reading guide

| You are... | Read |
|---|---|
| New to the project | [System overview](architecture/system-overview.md) → [Service catalog](architecture/service-catalog.md) → [ms-user README](services/ms-user/README.md) |
| Building a new service | [Engineering standards](standards/engineering-standards.md) (incl. the new-service checklist) → the other standards → [ms-user](services/ms-user/README.md) as reference implementation |
| Changing `ms-user` | [ms-user documentation](services/ms-user/README.md) and the relevant standard |
| Asking "why is it done this way?" | [Architecture decisions](architecture/architecture-decisions.md) |

## Status labels

Standards and decisions distinguish clearly between what is decided and what is not:

| Label | Meaning |
|---|---|
| **Standard** / **Accepted** | Decided by the project owner; follow it. |
| **Proposed** | Implemented or recommended, not yet explicitly approved project-wide. |
| **Not yet standardized** | Open question; do not decide it silently in code. |
| **ms-user deviation** | Existing code that does not meet a standard; do not copy it. |

Details: [Engineering standards → Status labels](standards/engineering-standards.md#status-labels).
