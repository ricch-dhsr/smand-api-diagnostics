# Office production manual address review — experimental 0.1

Base: Location Manager `office-picker-v058` at `cbd6789876f1c4587b461886aca4fac2331efe02` (15.6.26). Requires Oil Route picker build #131 or newer from `office-manual-review-v01`, commit `821d6b4e58b89cfee5eab846675a266211bac2b2`. No truck rollout. Existing Location Manager installation and signing certificate are preserved.

## Tasker action

Use `Tasker_Manual_Address_Review_v0.1.java.txt` as a Java Code action in an experimental office task. Set its timeout to **360 seconds or longer**. Invoke from the unresolved-address branch, while the tablet is unlocked. Process one ticket at a time; don't start concurrent requests. This code launches a separate explicit Activity for Result (no `NEW_TASK`), NOT a broadcast. No background result profile or clipboard parsing is needed.

Inputs, local variables (Tasker UI uses `%` prefixes):

* `manual_review_json`: one JSON object containing the exact original AI ticket address, reason, and provider evidence. Use the actual evidence returned for **this** ticket. Each point needs `label`, `color` (`#RRGGBB`), double `lat`, `lon`. Any `provider_evidence` JSON is retained in the request. Do not use nearby points as proof of identity. No points is valid; an optional `search_center` gives the picker a starting camera position, not an approvable candidate. Default camera center is New Salem.
* `manual_review_ticket_path`: actual absolute path to the **original ticket photograph associated with this address** (not a folder or re-sorted index). Use Tasker's proven FileProvider path; inaccessible or invalid images fail closed. A temporary read grant is provided to Location Manager and the Oil Route picker and revoked after completion.

Example only (synthetic coordinates, not validated delivery points):

```json
{"address":"Example ticket address, New Salem, MA","reason":"Provider identity mismatch — review","points":[{"label":"Google candidate","color":"#4285f4","lat":42.5,"lon":-72.33},{"label":"MassGIS candidate","color":"#37a05a","lat":42.5002,"lon":-72.3302}]}
```

## Review workflow

1. Dedicated review Activity validates request, caller and original image, and opens OsmAnd with the existing provider layer + draggable overlay when service and overlay permission are available. It does not import or use the experimental database. For unavailable OsmAnd, use the Activity's controls and custom picker fallback. Use current OsmAnd API permissions, floating-review permission and Location View accessibility as already configured in office. No new broad storage permission is required.
2. **View Ticket** opens the exact image. In **Custom location / map**, Oil Route's View Ticket receives the same content URI. Long-press the custom point, then Use location. This produces a pending selection, not approval. If picker is cancelled, previous pending selection stays unchanged. For provider selection, choose the labeled coordinates; long-press provider row in overlay to center on that provider. Paste coordinates is also available.
3. **Approve coordinates — return to Tasker** explicitly approves the selected point in the same office-region bounds used by the existing review (41–44 N, 74–69 W). Original AI text is never replaced. **Cancel selection** clears pending choice, not the review. **Cancel review** or Back in the dedicated Activity sends cancellation with no coordinates. Five-minute app timeout also returns no coordinates. Process recreation fails closed. Tasker waits up to 330 seconds; a missing/invalid or late response cannot approve a later request.
4. The Tasker action clears previous outputs before launching, then returns JSON in `manual_review_result` (also its Java Code return value), `manual_review_status` (`approved`, `cancelled`, `timeout`, `error`), `manual_review_request_id`, `manual_review_lat`, and `manual_review_lon` (only non-empty for approved). The JSON includes exact `address`, `request_id`, `status`, `reason`, and only for approved: `lat`, `lon`, `source_label`, `approval_mode:"manual"`. Tasker compares both request ID and exact original address before accepting an approval. A transport RESULT_OK is not itself approval; read the structured status. Tasker runtime exceptions/timeouts may be `error` rather than `timeout`; both mean unresolved.

## Production write boundary

The APK never writes production locations, aliases, delivery records, or provider evidence. Its dedicated review mode is fenced off even from its existing experimental database. The old manual import/review/management mode is unchanged. The bridge sets variables only, not a DB write. Route/Initial_Save should call the existing guarded Tasker transaction **only when** the action completed and status is `approved`, with the selected coordinate plus the original ticket text and exact current record identity. Re-resolve the identity inside the transaction, preserve existing locality/partial/park/account-conflict safeguards and audit original provider evidence. Do not treat manual coordinate approval as authorization to merge, rewrite aliases, or relocate an existing shared location. If a conflict requires additional confirmation, leave unresolved. No production write policy is enabled by this experimental bridge. The current production write tests cover automatic insertion and controlled rollback, not the final manual-write policy; test that separately on a disposable database before deployment.

## Acceptance checklist — office test tablet only

- Install successful Location Manager APK over existing version, confirm signing/update and OsmAnd API authorization. Install compatible picker baseline #131 if needed.
- Test actual ticket A with at least two discrepant points; verify ticket A in both View Ticket screens, OsmAnd markers and pending red marker. Check provider selection, custom long press, cancellation and adjustment. Verify approval JSON and full coordinate precision; original address must be unchanged.
- Test ticket B, different image and address; cancel picker then cancel review, including Back in dedicated Activity; confirm no coordinates and no stale A result. Check missing photo, impossible coordinates, missing picker, disconnected OsmAnd, timeout and rotation. All failures must stay unresolved.
- Test no candidates: search center is not a selectable provider. Custom or pasted point must be explicitly previewed and approved.
- Ensure layers disappear on close and old Location Manager marker, visual review, database management and Location View still work. Compare test database before/after review bridge (no writes); separately test Tasker transaction on disposable DB.

Neither the installation guide nor Proven Working Methods has been changed. Add confirmed methods only after physical-device acceptance.
