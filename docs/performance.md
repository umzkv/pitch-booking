# Performance notes

All numbers were measured on one laptop: Apple Silicon, 8 cores, 16 GB RAM, Docker Desktop with 8 CPUs and 7.75 GB.

## Search indexes

`EXPLAIN (ANALYZE, BUFFERS)` on PostgreSQL 17 with 50 000 pitches, 90 % of them approved, for the first page of 20 rows:

| Query | Plan | Execution time | Buffers |
|---|---|---|---|
| Order by price, no index | Seq Scan + top-N sort | 6.6 ms | 981 |
| Order by name, no index | Seq Scan + top-N sort | 7.2 ms | 981 |
| Order by price, `(status, price_per_hour, id)` | Index Scan | 0.08 ms | 23 |
| Order by price descending, same index | Index Scan Backward | 0.06 ms | 23 |
| Order by name, `(status, name, id)` | Index Scan | 0.05 ms | 23 |

A partial index `... WHERE status = 'APPROVED'` was tried first. It works for a literal, but the application sends the
status as a parameter. With a generic plan PostgreSQL cannot prove that `$1` equals `'APPROVED'` and falls back to
the sequential scan (6.6 ms). The composite index has no such condition.

Known remaining costs at this size:

- `count(*)` for the total number of pages reads the whole table: 5 ms.
- A substring filter by name that matches nothing: 21 ms. A `pg_trgm` index would help, but a city has hundreds of
  pitches rather than tens of thousands, so it was not added.

## N+1 queries

A page of pitches needs the opening hours of every pitch. `hibernate.default_batch_fetch_size` loads them with one
additional `IN` query. A join fetch would be wrong here: joining a collection multiplies rows, so `LIMIT` can no longer
be applied in SQL. Bookings are loaded together with their pitch and player by an entity graph, because these are
to-one associations. Tests assert the number of statements in both cases.

## Load test

Reproduce:

```bash
docker compose exec -T postgres psql -U pitch_booking -d pitch_booking < load-test/seed.sql
```

```bash
docker run --rm --network pitchbooking_default -v "$PWD/load-test:/scripts:ro" -e BASE_URL=http://booking-app:8080 grafana/k6:2.4.0 run /scripts/search.js
```

Restart the application with `CACHE_TYPE=none` or `CACHE_TYPE=redis` between runs. The network name depends on the
directory name.

Scenario: 50 virtual users without pauses, 10 s warm-up, 20 s measurement, 45 distinct queries over 2000 pitches. Runs
alternated between the modes on the same image. The request rate is the number of measured requests divided by 20 s.

| Run | Cache | Requests | Requests/s | Median | p95 | p99 | Errors |
|---|---|---|---|---|---|---|---|
| 1 | none | 107 387 | 5369 | 7.81 ms | 21.05 ms | 30.02 ms | 0 |
| 2 | Redis | 183 428 | 9171 | 4.99 ms | 9.54 ms | 12.83 ms | 0 |
| 3 | none | 88 841 | 4442 | 9.19 ms | 26.24 ms | 39.26 ms | 0 |
| 4 | Redis | 159 282 | 7964 | 5.50 ms | 11.56 ms | 18.11 ms | 0 |

Conclusions:

- On average the cache gives about 1.7 times more requests per second and reduces p95 by more than half.
- Runs in the same mode differ by up to 17 %, so smaller effects could not be detected with this setup.
- The workload favours the cache: 45 queries repeat constantly and nothing changes the pitches. With many different
  filters or frequent edits the benefit is smaller.
- PostgreSQL alone already serves thousands of searches per second. For the real size of the city the cache is not
  necessary; it is an optimization with a cost, which is a possible 60 seconds of outdated data when Redis fails.
