# Delivery failure recovery

The API commits an outbox row with the document mutation. Its dispatcher locks one due row and awaits a broker confirmation or successful object deletion. Retry delays start at two seconds and double. Failure eight sets `exhausted_at` and stops automatic delivery. V11 also parks existing rows with eight or more attempts. The document may remain `UPLOADED` while dispatch is blocked.

1. Use a restricted maintenance connection to run `psql -f infrastructure/monitoring/outbox.sql`. Investigate any exhausted deliveries and unexpected backlog growth. The result contains at most 100 event details.
2. Verify the tenant, event and job. Check broker connectivity for ingestion or storage availability for deletion. Resolve the underlying issue and confirm that replay is appropriate. Replays can redeliver an already processed job.
3. Record operator approval and run `psql -v org=ORG_UUID -v event=EVENT_UUID -f scripts/requeue-outbox.sql` with actual UUIDs. The command resets only a parked event in the specified organization. Zero rows means nothing was changed.
4. Check backlog and job state. The worker separately limits processing to three attempts. An administrator can retry a `FAILED` ingestion through the document API; that action creates a new job and audit entry.

For local shutdown use the Compose `down` command in [the demo guide](DEMO.md#verify-and-stop). Keep named volumes and their credentials. Before upgrades, back up PostgreSQL and originals together and verify restoration in a separate environment.
