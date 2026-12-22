# offline_regions

Builds `android/app/src/main/assets/offline_regions.json` (schema 3), the list
of offline map areas in Settings -> Offline maps. Dev-time only: the app
makes no network request for it.

```
python3 -I tools/offline_regions/build_regions.py [--out PATH]
```

Python 3, standard library only (a small shapefile reader is built in).

## Source

Natural Earth 1:10m cultural data, version 5.1.1, public domain
(https://www.naturalearthdata.com):

- https://naciscdn.org/naturalearth/10m/cultural/ne_10m_admin_0_countries.zip
- https://naciscdn.org/naturalearth/10m/cultural/ne_10m_admin_1_states_provinces.zip

The zips are cached in `tools/offline_regions/.cache/` (ignored by git).
Delete the cache to download again.

## Rules

- Tile count and limit: same formula as `OfflineEstimate.tiles`
  (z4..14 vector plus z4..6 raster, `TILE_LIMIT` 200 000). Boxes are rounded
  outward to 2 decimals before the check, so every leaf fits in the app.
- Country parts closer than 300 km stay together (Saaremaa, Bornholm,
  Corsica). Farther parts of 100 km2 or more are own entries named
  "Country - Part" (French Guiana, Svalbard, Alaska, Hawaii). Smaller remote
  islets are dropped. No box crosses the antimeridian (NE already splits
  there, so the east part is an own entry, for example Chukotka).
- An entry above the limit gets `regions`: its admin-1 units (grouped by the
  NE `region` field when a country has more than 100 units). A unit above
  the limit is cut by a grid into the fewest cells that fit, cells without
  land are dropped, named with compass words ("Alaska - north-west") or
  "part N". Far island groups of a unit are own leaves ("north islands").
- Crimea: Natural Earth lists the Autonomous Republic of Crimea and
  Sevastopol under Russia. The app follows the internationally recognised
  borders (UN General Assembly resolution 68/262). The generator moves both
  admin-1 units and the Crimea admin-0 polygon to Ukraine. Ukraine has the
  regions "Ukraine – Autonomous Republic of Crimea" and "Ukraine – Sevastopol";
  Russia has none.
- Admin-1 records with the same name and type in one country are merged into
  one entry. The same name with different types (city and region) keeps the
  type in brackets. A merged box above the limit is cut by the grid as usual.
- UK regions are prefixed with the nation from the NE `geonunit` field
  ("United Kingdom – Scotland – Eastern", "United Kingdom – Wales – East").
- Skipped: Antarctica, claims, military bases, reefs, buffer zones.
- Names are unique; the separator is an en dash with spaces. ids are
  slugs of the names.
- Output is deterministic (sorted: continent, then name; no timestamps).
