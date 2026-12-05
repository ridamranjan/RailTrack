CREATE TABLE IF NOT EXISTS "train-info" (
  train_number TEXT PRIMARY KEY NOT NULL,
  fetched_at_ms INTEGER NOT NULL,
  raw_response TEXT NOT NULL CHECK (json_valid(raw_response))
) STRICT;

CREATE TABLE IF NOT EXISTS "train-track" (
  train_number TEXT PRIMARY KEY NOT NULL,
  origin_date TEXT NOT NULL,
  fetched_at_ms INTEGER NOT NULL,
  raw_response TEXT NOT NULL CHECK (json_valid(raw_response))
) STRICT;

CREATE TABLE IF NOT EXISTS "train-between" (
  from_station TEXT NOT NULL,
  to_station TEXT NOT NULL,
  fetched_at_ms INTEGER NOT NULL,
  raw_response TEXT NOT NULL CHECK (json_valid(raw_response)),
  PRIMARY KEY (from_station, to_station)
) STRICT;
