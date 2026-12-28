# Business rules

## Time

- All instants are stored in UTC (`timestamptz`) and exchanged as ISO-8601.
- Opening hours are local to the pitch. The default time zone is `Asia/Bishkek`.
- `closesAt <= opensAt` means that the pitch closes on the next day; equal values mean 24 hours.
- Intervals are half-open: `[start, end)`. Adjacent bookings do not conflict.

## Creating a booking

- Starts on a 30-minute boundary, lasts from 1 to 3 hours, starts in the future and at most 30 days ahead.
- Lies completely inside the opening hours. Hours of adjacent days are joined.
- `total_price` is calculated once and does not follow later price changes.

## Statuses

| From | To | Who | Condition |
|---|---|---|---|
| `PENDING` | `CONFIRMED` | pitch owner | before `expires_at` |
| `PENDING` | `EXPIRED` | system | at or after `expires_at` |
| `PENDING`, `CONFIRMED` | `CANCELLED` | player | at least 6 hours before the start |
| `PENDING`, `CONFIRMED` | `CANCELLED` | pitch owner | before the start, with a reason |

Every other transition is rejected with `409`. An overdue `PENDING` booking does not occupy its slot even before the
background job has processed it.

## Assumptions

The original specification was not available in the repository. These rules were chosen during development and
should be compared with it:

| Topic | Decision |
|---|---|
| Booking length | A multiple of 30 minutes, so that the end is aligned as well |
| Confirmation deadline | 15 minutes, but never later than the start of the booking |
| Late cancellation by player | The 6-hour rule also applies to `PENDING` bookings |
| `Idempotency-Key` | Optional; the first response is `201`, a replay is `200` |
| Roles | Only players book; an owner needs a separate player account |
| Moderation | A new pitch is invisible until approved. Editing a rejected pitch sends it to review again, editing an approved one does not |
| Foreign resources | `403`, except for unapproved pitches, which look like `404` |
| Opening hours | One interval per weekday, aligned to 30 minutes. Changes do not affect existing bookings |
| Currency | All prices are in Kyrgyz som; the currency is not stored |
