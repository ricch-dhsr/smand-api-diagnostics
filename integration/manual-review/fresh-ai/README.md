# Fresh AI to manual review — pre6-ai (TEST ONLY)

Use the current tested Location Manager build 15.6.28 (#82) and Oil Route
picker APK; no Android application source changes.

The standalone Tasker task is assembled from:
- the actual Gemini Java OCR action (act31) in the user's Dec 18
  `Ai_Pics_New_new.tsk(2).xml`, using the existing `Gemini_API_Key` and
  `Gemini_Model` global variables; no credentials copied into the export.
  Only the diagnostic log path and percent-prefixed variable references in
  descriptive text were changed.
- the proven photo/address overlay editor (act37) in the Dec 18
  `Initial_Save_new.tsk(2).xml`. The isolated test requires explicit Done;
  losing focus, no items or Abort cannot authorize validation.
- the tablet-tested pre5 SQLite transaction and Location Manager bridge,
  with a distinct fresh_ai_test mode and request-scoped local folder/route
  identity rather than changing the production Current_* globals.

Select an existing original ticket folder (test routes may be copies). The
first action contains the exact folder name; the second accepts AUTO for
the existing standard roots or the explicit parent directory. The
preflight only supports JPG/JPEG files as in the existing Gemini action.
2–100 photos, with unique case-insensitive filenames, are supported.

Real OCR runs using the user's configured Gemini model. The ordered image
list and original OCR list must match the real fenced return. A complete
pair list is required before showing the original photo editor. After the
operator corrects the text and explicitly taps Done, Tasker rechecks the
same photo sequence and exact address/index pairing before opening the
marker-protected disposable DB. No AI-supplied coordinates are trusted.
An audit row includes the actual original OCR address, whether the
operator changed it, the original ticket filename, and verification result.

Known-good locations bypass geocoding. Optional local Google geocoding key
defaults to OFF; without it unresolved ordinary addresses go to manual
review. Operator may privately copy their existing local key action to the
test to exercise automatic verification. The OCR key is separate. Real AI
requests use the user's existing Gemini account and may incur charges.
Only Tasker's existing guarded transactions can write the fixture. No
production DB, legacy working address files, images, production route
state, or dispatch outputs are changed. Cancellation leaves that row
unresolved and continues the test batch; earlier approved rows remain saved.
A full route may still contain unresolved park/unit or identity conflicts;
do not publish a route based on this test.

The Tasker XML is supplied privately, with a sample route name. Source
files in this directory do not embed a route name or any API credential.
Host tests exercise the actual preflight and pair/confirmation guards using
Tasker stubs, and prior host tests exercise the transaction logic. Fresh
Gemini OCR, paired photo review and multi-ticket lifecycle require
physical tablet testing.
