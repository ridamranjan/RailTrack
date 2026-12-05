const MAX_RAW_RESPONSE_BYTES = 1_900_000;
const MONTHS = "JAN FEB MAR APR MAY JUN JUL AUG SEP OCT NOV DEC".split(" ");

const SAVE_INFO = `
  INSERT INTO "train-info" (train_number, fetched_at_ms, raw_response)
  VALUES (?, ?, ?)
  ON CONFLICT(train_number) DO UPDATE SET
    fetched_at_ms = excluded.fetched_at_ms,
    raw_response = excluded.raw_response
  WHERE excluded.fetched_at_ms >= "train-info".fetched_at_ms
`;

const SAVE_TRACK = `
  INSERT INTO "train-track" (train_number, origin_date, fetched_at_ms, raw_response)
  VALUES (?, ?, ?, ?)
  ON CONFLICT(train_number) DO UPDATE SET
    origin_date = excluded.origin_date,
    fetched_at_ms = excluded.fetched_at_ms,
    raw_response = excluded.raw_response
  WHERE excluded.fetched_at_ms >= "train-track".fetched_at_ms
`;

const SAVE_BETWEEN = `
  INSERT INTO "train-between" (from_station, to_station, fetched_at_ms, raw_response)
  VALUES (?, ?, ?, ?)
  ON CONFLICT(from_station, to_station) DO UPDATE SET
    fetched_at_ms = excluded.fetched_at_ms,
    raw_response = excluded.raw_response
  WHERE excluded.fetched_at_ms >= "train-between".fetched_at_ms
`;

export async function cachedTrainResponse(db, kind, value, other) {
  const query = kind === "schedule" ? 'SELECT raw_response, fetched_at_ms FROM "train-info" WHERE train_number = ?'
    : kind === "live" ? 'SELECT raw_response, fetched_at_ms FROM "train-track" WHERE train_number = ? AND origin_date = ?'
    : 'SELECT raw_response, fetched_at_ms FROM "train-between" WHERE from_station = ? AND to_station = ?';
  const keys = kind === "schedule" ? [value] : [value, other];
  return (await db.prepare(query).bind(...keys).first()) ?? null;
}

export async function saveTrainResponse(db, kind, value, other, result) {
  if (kind === "pair") {
    if (!Array.isArray(result.data)) throw new Error("Invalid station-pair response");
  } else {
    const echoedNumber = kind === "schedule" ? result.data?.trainInfo?.train_no : result.data?.trainNo;
    if (String(echoedNumber) !== value) throw new Error("Invalid train number in RailKit response");
    if (kind === "live") {
      const [year, month, day] = other.split("-");
      const validDates = [other, [day, month, year].join("-"), [day, MONTHS[Number(month) - 1], year].join("-")];
      if (!validDates.includes(String(result.data?.date).toUpperCase())) {
        throw new Error("Invalid origin date in RailKit response");
      }
    }
  }
  if (new TextEncoder().encode(result.rawResponse).byteLength > MAX_RAW_RESPONSE_BYTES) {
    throw new Error("Raw RailKit response exceeds D1 storage limit");
  }

  const keys = kind === "schedule" ? [value] : [value, other];
  const query = kind === "schedule" ? SAVE_INFO : kind === "live" ? SAVE_TRACK : SAVE_BETWEEN;
  await db.prepare(query).bind(...keys, result.fetchedAt, result.rawResponse).run();
}
