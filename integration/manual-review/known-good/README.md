# Office review parity — build 15.6.28 / Tasker pre5

Baseline: tested office-picker-v058 workflow and build 15.6.27 Tasker bridge.
The legacy experimental review remains intact. This patch affects the dedicated
Tasker review only; existing route and truck workflows are unchanged.

| Previously tested workflow | Dedicated Tasker review |
| --- | --- |
| OsmAnd verification map, provider markers, map fit, stacking, selection and adjusted selection | Reuses original reviewMap, provider layers, settings, and overlay |
| Google/MassGIS/OsmAnd provider identity and distance details | Uses actual Tasker evidence and the prior comparison routine; can request an OsmAnd offline candidate for explicit review |
| Purple known-good locations, nearby search radius, location info and aliases, map centering | Reuses color and radius, reads all authoritative locations and aliases from a request-scoped read-only snapshot; never approves a point solely because it is nearby |
| Marker visibility and stacking | Separate full-reference toggle and provider visibility; reference layer is below provider/selected markers |
| View Ticket and Location View | Preserves tested bridge and custom picker; adds read-only reference inspection |
| Previous/next/skip/import/export/batch review | Remains in the legacy mode; Tasker owns production batch and per-ticket decisions |
| History, DB management, alias/merge/split/relocate/delete | Remains available in the legacy experimental review; not exposed through the production request (Tasker is the only production database writer) |
| Cancel and approve | Correlated result, cleanup of request layers and file grants; Tasker transaction guards unchanged |

Snapshot: bounded UTF-8 KGR1 file via Tasker FileProvider, not a giant intent extra.
Version pre5 transmits all location IDs, coordinates, verification metadata, and
aliases. References do not enter provider Fit, automatic verification, or direct
approval. Snapshot receipt, visible count and whether fully shown are reported.
OsmAnd layers are sent in bounded chunks (at most 96 underlying locations each),
using the existing AIDL map API. Full visibility and cleanup after a request,
especially large layer rendering and activity transitions, require real tablet
testing. The Tasker task remains locked to the disposable marked test database.
