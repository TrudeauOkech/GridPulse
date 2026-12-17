# 0001 Geohash areas instead of PostGIS

**Status:** accepted

## Context

Phones need to tell the server roughly where they are so that losses can be grouped by area. The server needs to group, store and query those areas, and the map needs to draw them.

Two options were considered:

1. Send coordinates and use PostGIS to cluster nearby points.
2. Snap the location to a fixed grid on the phone and send only the grid cell.

## Decision

Phones send a geohash at precision 6 (about 1.2 km by 0.6 km near the equator). The server treats the cell as an opaque key: it groups by it, partitions Kafka by it and stores the cell's bounding box for map queries.

## Consequences

* Exact coordinates never leave the phone, which is the strongest privacy guarantee we can give, and the app needs no background location permission.
* Grouping is an equality check, so the detector is simple and fast, and Kafka partitioning by cell gives per-area ordering for free.
* Plain Postgres is enough. The official PostGIS images are not built for ARM, which matters for local development on Apple Silicon.
* An outage that straddles a cell boundary shows up as two neighbouring cells. On the map this looks natural. If it becomes a problem, neighbour cells can be merged at query time, since geohash neighbours are cheap to compute.
