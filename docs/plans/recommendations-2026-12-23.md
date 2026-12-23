# Trailkeeper Offgrid — recommendations after 0.3.13 (2026-12-23)

Status: RESEARCH ONLY. Nothing here is approved or planned yet.

Sources:
- A full-app inventory of the UI and the data layer (Explore agent, read-only).
- A full-app security and robustness audit of tag v0.3.13 (security-tester, opus). The earlier audits covered only diffs.
- Web research on comparable apps (scout). The scout read search snippets only, not the full pages.
- Main-session checks of the most important claims (marked "checked").

K = `android/app/src/main/java/com/asnidev/trailkeeperoffgrid`.

Order: risk to the user's data and to app start first, then core trail-work workflows, then field quality, then later work.

## Why the earlier research missed items

- Three of the four "later version" items (structure-type import limit, custom-area range check, hash in `build_regions.py`) come from code written in 0.3.13 (F6, F10). They did not exist during the 0.3.12 research.
- The missing task delete is old. The 0.3.12 research was a code review for F-Droid rules and bugs (items D-a … D-g). It was not a per-entity inventory of create / edit / delete / export.
- Old bugs found only in 0.3.13 (the photo crash, unsafe id paths, the download stop on timeout) were missed because the security reviews covered only diffs, the release build was not tested with photos, and the emulator network was fast.
- Process change: a full-app audit and a per-entity inventory before each minor release. The release test list gets three items: data with photos in the release build, a slow network, and create / edit / delete for each entity.

## P1 — Fix in the next release (crash and data-safety risks)

1. **Bad coordinates crash the map on every open (checked).**
   - `K/data/Gpx.kt:89-90` accepts lat/lon such as 91, NaN or Infinity, and a missing value becomes 0.0.
   - `K/ui/map/MapGeo.kt:223` builds `LatLng` with no guard, and `MapGeo.bounds()` runs on the main thread (`K/ui/map/ProjectMapView.kt:483,497`). `K/data/Geo.kt:166,170` has the same problem.
   - Trails are org-wide, so one bad trail can break every project map. The user cannot recover without a Replace restore or Clear data.
   - Fix: reject non-finite or out-of-range points at GPX parse and in `sanitized()`. Guard `pair()`.
2. **One very large geometry row crashes a list each time it loads.** There is no limit on points per GPX segment (`K/data/Backup.kt:352-371`) or on `geometryJson` length in share or backup rows. A row over the 2 MB SQLite CursorWindow throws in the Room flows (`K/data/local/Daos.kt:35,232`). Fix: simplify or limit the points (for example 20 000).
3. **Share import writes more than its preview shows, and it overwrites the user's own rows.** `K/data/ShareBundle.kt:368-395` writes every table in the bundle, whatever the scope. A "Structure" share can also add or overwrite tasks, trails and tracks. This includes the old open item S4 (same-id upsert). Fix: import only the tables of the scope. Never overwrite an existing local row silently.
4. **Errors that the app swallows (checked, smaller than the inventory said).**
   - Correction: the route save (`K/ui/record/RouteTab.kt:204`), the structure and inspection actions and the segment-work delete DO show a message. A failed route save keeps the points, because `TrackRecorder.reset()` runs only after a successful save.
   - Truly silent: report resolve, report delete, trail delete and the trail project toggle (`K/ui/projects/ProjectDetailViewModel.kt:147,151,155,163`).
   - Fix: show a message on these four failures.
5. **Task delete (checked).** `LocalStore.deleteTask` (`K/data/LocalStore.kt:191`) exists but has no caller. Add Delete, with a confirmation, in the task detail.

## P2 — Core workflow gaps (high relevance for trail crews)

6. **Volunteer-hours report and CSV export.**
   - The app records hours, crew and person-hours (segment work), but it cannot export them in a readable form. The backup has only JSON and GeoJSON.
   - Grants and land managers ask for volunteer hour totals and often for their value in money. Trailforks exports work data by date range, and Independent Sector publishes a yearly value per volunteer hour.
   - Proposal: a per-project CSV of work records (date, job type, hours, crew, person-hours, quantity), with a date range. An optional total, with an hourly value that the user enters.
7. **Inspection forms (checklists) cannot be created (checked).** Nothing writes `InspectionFormEntity` except the backup import (`K/data/Backup.kt:238`). Inspections work only as "Freeform". Proposal: seed a few default forms (culvert, bridge, drain) or add a simple form editor.
8. **Job types cannot be managed.** The app seeds them once (`K/data/LocalStore.kt:923`), and there is no screen to add, rename or delete one. Productivity can use only the seeded job types.
9. **Find things in your own data.** There is no task filter (open, done, priority), no search over tasks, trails or structures, and no view for done tasks. A long project list becomes hard to use.
10. **Edit what you created.**
    - Missing: trail rename, route rename, trail-report edit, photo caption, note edit.
    - Missing: GPX export of a single trail or route. GPX export exists only as one bulk zip in Settings (`K/data/Backup.kt:283`).
11. **Reminders link to their item, with a toggle per reminder type.** The inbox has no link to the structure or task, and there is only one global switch (`K/ui/settings/SettingsScreen.kt:777`).

## P3 — Field quality and reach

12. **Keep the screen on while recording or measuring, and guard unsaved recordings.** These are in BLUEPRINT §8.1, and they are not implemented.
13. **Translations.** About 300 texts are hard-coded in Kotlin, and `strings.xml` has 1 string. F-Droid users are international. Move the texts to `strings.xml` first, then add languages (for example Latvian). This is a large, mechanical job.
14. **Main-thread file work (risk of "app not responding" on old phones).** `K/ui/record/RouteTab.kt:445`, `K/ui/settings/SettingsViewModel.kt:142-143,178` and `K/ui/map/WorldOutline.kt:67` do file or JSON work on the main thread. Move it to `Dispatchers.IO`.
15. **Location privacy on Android 8 and 9.** minSdk is 26, and there `getExternalFilesDir` is readable by apps with storage permission. `tracks/*.json` holds full GPS history. Move tracks and photos to internal storage, or set minSdk to 29.
16. **Undo after delete.** Deletes ask first, but there is no "Undo" snackbar.
17. **GPX import hardening.** The whole file is read into memory (`K/data/Backup.kt:340-341`) and only `Exception` is caught. Add a size limit and reject DOCTYPE.
18. **Smaller security items.**
    - Build the map GeoJSON with Gson, not string pasting (`K/ui/map/MapGeo.kt:162-168`).
    - Accept only `content://` share intents (`K/MainActivity.kt:56-62`).
    - Add `dataExtractionRules`.
    - The three items from the 0.3.13 audit: the limit on structure types added per import, the custom-area range check, and the hash check in `build_regions.py`.
19. **Accessibility and map aids.** Icon buttons without a content description (`RouteTab.kt:382`, `SettingsScreen.kt:384,456` and others), and a map scale bar.

## P4 — Later or needs a decision

20. **Phone-to-phone exchange beyond share files.** Crews with several phones must merge their work. Comparable apps (QField, Mergin Maps) sync through USB or a server. A no-server design could merge workspace exports with conflict rules. This is large. Decide first.
21. **Planned in BLUEPRINT and not built:**
    - elevation profile, a standalone map ruler, track trim;
    - update of a downloaded map region;
    - weekly backup reminder, CSV and manifest in the workspace zip;
    - self-update check (§7.6). Possibly not wanted, because F-Droid handles updates.
22. **Legacy code from the online app.** The `work_logs` table has no UI, and `maybeAutoWorkLog` is an empty stub (`K/data/LocalStore.kt:199`). Members and messages tables, and the `refresh()` no-ops. Decide: remove, or build the "auto work log when a task is done" feature.
23. **Project archive / status, and a tablet layout.**

## Suggested next step

A 0.3.14 plan with P1 items 1-5. Then a 0.4.0 plan for the P2 workflow items, starting with item 6 (volunteer-hours CSV) and item 7 (inspection forms).

## Part 7 — Repository presentation (before the 0.4.0 release, after Part 3 passes)

The user asked for this on 2026-12-23. Do it after the P3 security audit and tests pass, so that the manual shows the final 0.4.0 features.

- `.github/FUNDING.yml` with `ko_fi: asnidev`. GitHub then shows a "Sponsor" button.
- A Ko-fi badge and link (https://ko-fi.com/asnidev) at the top of `README.md`.
- `README.md` rewrite: short description, screenshots, download links (F-Droid, GitHub release), feature list, privacy statement, license and NOTICE.
- `docs/USER_GUIDE.md`: a user manual with screenshots from the emulator. One section for each screen: projects, map and offline areas, route recording, trails and GPX, tasks and photos, work and hours export, structures and inspections, reports, share and backup, settings.
- GitHub repository description and topics: update to the 0.4.0 features (`gh repo edit`).
- `CHANGELOG.md` from `metadata/.../changelogs/*.txt`.
- `SECURITY.md` (how to report a problem), issue templates (bug report, feature request).
- F-Droid metadata: check that the description and screenshots in `metadata/` agree with the README.
- Show the README and the manual to the user before the commit.
