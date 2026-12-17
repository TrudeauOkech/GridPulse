package io.gridpulse.outage;

import io.gridpulse.detection.CellAssessment;
import io.gridpulse.detection.OutageStatus;
import io.gridpulse.geo.Geohash;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Stores outages. A cell has at most one open outage (enforced by a partial unique index); when the cell
 * recovers the outage is closed with {@code ended_at} and kept for history.
 */
@Repository
public class OutageRepository {

    private static final String COLUMNS = """
            id, cell, status, started_at, confirmed_at, ended_at, affected_devices, active_devices,
            peak_affected, score, south, west, north, east
            """;

    private final JdbcClient jdbc;

    public OutageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Opens, updates or closes the cell's outage to match the assessment. Caller must hold the cell lock. */
    public void apply(CellAssessment assessment, Instant now) {
        Optional<OutageView> open = findOpen(assessment.cell());
        if (!assessment.isOutage()) {
            open.ifPresent(outage -> close(outage.id(), now));
            return;
        }
        if (open.isPresent()) {
            update(open.get(), assessment, now);
        } else {
            insert(assessment, now);
        }
    }

    public Optional<OutageView> findOpen(String cell) {
        return jdbc.sql("select " + COLUMNS + " from outages where cell = :cell and ended_at is null")
                .param("cell", cell)
                .query(OutageRepository::map)
                .optional();
    }

    public List<OutageView> findOpen() {
        return jdbc.sql("select " + COLUMNS + " from outages where ended_at is null order by started_at")
                .query(OutageRepository::map)
                .list();
    }

    public List<OutageView> findOpenWithin(double south, double west, double north, double east) {
        return jdbc.sql("select " + COLUMNS + """
                         from outages
                        where ended_at is null
                          and north >= :south and south <= :north
                          and east >= :west and west <= :east
                        order by started_at
                        """)
                .param("south", south)
                .param("west", west)
                .param("north", north)
                .param("east", east)
                .query(OutageRepository::map)
                .list();
    }

    public List<OutageView> findSince(Instant since) {
        return jdbc.sql("select " + COLUMNS + """
                         from outages
                        where ended_at is null or ended_at >= :since
                        order by started_at desc
                        limit 500
                        """)
                .param("since", Timestamp.from(since))
                .query(OutageRepository::map)
                .list();
    }

    public List<String> cellsWithOpenOutage() {
        return jdbc.sql("select cell from outages where ended_at is null")
                .query(String.class)
                .list();
    }

    private void insert(CellAssessment a, Instant now) {
        Geohash.Bounds b = Geohash.bounds(a.cell());
        jdbc.sql("""
                        insert into outages (cell, status, started_at, confirmed_at, affected_devices, active_devices,
                                             peak_affected, score, south, west, north, east, updated_at)
                        values (:cell, :status, :startedAt, :confirmedAt, :affected, :active,
                                :affected, :score, :south, :west, :north, :east, :now)
                        """)
                .param("cell", a.cell())
                .param("status", a.status().name())
                .param("startedAt", Timestamp.from(a.startedAt()))
                .param("confirmedAt", a.status() == OutageStatus.CONFIRMED ? Timestamp.from(now) : null)
                .param("affected", a.affectedDevices())
                .param("active", a.activeDevices())
                .param("score", a.score())
                .param("south", b.south())
                .param("west", b.west())
                .param("north", b.north())
                .param("east", b.east())
                .param("now", Timestamp.from(now))
                .update();
    }

    private void update(OutageView existing, CellAssessment a, Instant now) {
        boolean newlyConfirmed = a.status() == OutageStatus.CONFIRMED && existing.confirmedAt() == null;
        jdbc.sql("""
                        update outages
                           set status = :status,
                               started_at = least(started_at, :startedAt),
                               confirmed_at = coalesce(confirmed_at, :confirmedAt),
                               affected_devices = :affected,
                               active_devices = :active,
                               peak_affected = greatest(peak_affected, :affected),
                               score = :score,
                               updated_at = :now
                         where id = :id
                        """)
                .param("status", a.status().name())
                .param("startedAt", Timestamp.from(a.startedAt()))
                .param("confirmedAt", newlyConfirmed ? Timestamp.from(now) : null)
                .param("affected", a.affectedDevices())
                .param("active", a.activeDevices())
                .param("score", a.score())
                .param("now", Timestamp.from(now))
                .param("id", existing.id())
                .update();
    }

    private void close(long id, Instant now) {
        jdbc.sql("update outages set ended_at = :now, affected_devices = 0, updated_at = :now where id = :id")
                .param("now", Timestamp.from(now))
                .param("id", id)
                .update();
    }

    private static OutageView map(ResultSet rs, int rowNum) throws SQLException {
        double south = rs.getDouble("south");
        double west = rs.getDouble("west");
        double north = rs.getDouble("north");
        double east = rs.getDouble("east");
        return new OutageView(
                rs.getLong("id"),
                rs.getString("cell"),
                OutageStatus.valueOf(rs.getString("status")),
                instant(rs.getTimestamp("started_at")),
                instant(rs.getTimestamp("confirmed_at")),
                instant(rs.getTimestamp("ended_at")),
                rs.getInt("affected_devices"),
                rs.getInt("active_devices"),
                rs.getInt("peak_affected"),
                rs.getDouble("score"),
                new OutageView.Area(south, west, north, east, (south + north) / 2, (west + east) / 2));
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
