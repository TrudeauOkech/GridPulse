-- Append-only log of every accepted event. The primary key doubles as the deduplication guard.
create table device_events (
    event_id     uuid primary key,
    device_id    varchar(64)  not null,
    type         varchar(20)  not null,
    cell         varchar(12)  not null,
    confidence   varchar(8),
    occurred_at  timestamptz  not null,
    received_at  timestamptz  not null
);

create index device_events_cell_occurred on device_events (cell, occurred_at desc);
create index device_events_received on device_events (received_at);

-- Latest known state of each phone. One row per phone.
create table device_state (
    device_id            varchar(64) primary key,
    cell                 varchar(12) not null,
    last_seen_at         timestamptz not null,
    lost_at              timestamptz,
    lost_confidence      varchar(8),
    last_power_event_at  timestamptz
);

create index device_state_cell on device_state (cell);

-- Outages per cell. Open while ended_at is null; kept afterwards for history.
create table outages (
    id                bigserial primary key,
    cell              varchar(12)      not null,
    status            varchar(12)      not null,
    started_at        timestamptz      not null,
    confirmed_at      timestamptz,
    ended_at          timestamptz,
    affected_devices  integer          not null,
    active_devices    integer          not null,
    peak_affected     integer          not null,
    score             double precision not null,
    south             double precision not null,
    west              double precision not null,
    north             double precision not null,
    east              double precision not null,
    updated_at        timestamptz      not null
);

create unique index outages_one_open_per_cell on outages (cell) where ended_at is null;
create index outages_ended_at on outages (ended_at);
