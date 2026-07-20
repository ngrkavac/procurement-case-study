# Running and reviewing this submission

This is the "instructions for running and reviewing the result" the
README's Handing it back section asks be included with the submission
email. It covers everything built on top of the forked `master`, in the
order it was built, with a walkthrough for each piece.

## What was built, and in what order

Three logical units of work, each its own branch off the previous one —
map these to the PR numbers in the submission email:

1. **Design note** (`docs/DESIGN.md`) — the completed design document:
   domain model, integration contract, data ownership, state flow,
   failure modes, testing strategy, trade-offs, and roadmap.
2. **Core integration** — the required prototype:
   - `invoice-app` validates `purchase_request_number` against `pr-app`
     on invoice create/update (backend-to-backend HTTP call, guarded by a
     shared `X-Internal-Api-Key` header), rejecting unknown PR codes and
     degrading to a 503-flavored error if `pr-app` is unreachable rather
     than silently accepting bad data.
   - `pr-app`'s PR detail view lists that PR's linked invoices (a
     symmetrical backend-to-backend call the other way).
   - Both frontends show this live, not just the raw stored string: the
     invoice's "linked PR" card shows the PR's current name/status; the
     PR's detail view lists its invoices with their status/sum.
   - First-ever automated test suites for both backends.
3. **Extensions** — two small, narrowly-scoped slices on top of the core
   integration (see `docs/DESIGN.md`'s "Implemented in this pass" and
   Roadmap sections for why these two and not the others):
   - **Supplier auto-fill.** `Invoice.supplier` now auto-fills and locks
     from the linked PR's `supplier_name` whenever a valid PR code is
     present on create or update, instead of accepting a free-text value
     that could drift from the PR's own supplier.
   - **Requested/invoiced/paid reconciliation.** `PurchaseRequest` gained
     a `requested_amount`; its detail view now shows the invoiced and paid
     totals from linked invoices against it, flagging either in red when
     it exceeds what was requested.

## Running the stack

From the repo root:

```bash
docker compose up --build
```

If you're re-running this against a stack you'd already brought up for an
earlier review pass, reset the database volume first — the reconciliation
slice adds a required column, and this repo doesn't run migrations
(`Base.metadata.create_all` only adds new tables, not new columns to
existing ones):

```bash
docker compose down -v && docker compose up --build
```

| Service                                 | URL                                    |
| ---------------------------------------- | -------------------------------------- |
| PR app (frontend)                        | http://localhost:5173                  |
| PR app — OpenAPI docs (FastAPI)          | http://localhost:8001/docs             |
| Invoice app (frontend)                   | http://localhost:5174                  |
| Invoice app — OpenAPI docs (Swagger UI)  | http://localhost:8002/swagger-ui.html  |

Seed users (all password `password123`): `alice` / `bob` (employee),
`finadmin` (finance). The invoice app only accepts `finance` users; the PR
app accepts both, with different actions exposed per role.

## Walkthrough — everything in one pass

This drives one PR and one invoice through the whole flow, touching the
core integration and both extension slices in the order they'd naturally
come up.

1. Log into pr-app (`:5173`) as `alice`. Click **Create New Purchase
   Request**. Fill in request name, supplier name, supplier email, request
   details, and the new **Requested amount** field (e.g. `5000`) — it's
   required. Submit; note the generated code (e.g. `PR-3`).
2. Still as `alice`, open the PR and click **Send for approval**.
3. Log into pr-app as `finadmin` and **Approve** it.
4. View the PR again. **Requested amount** shows `$5000.00`; "Linked
   invoices" says "No linked invoices yet." (no reconciliation numbers
   shown yet — those only appear once at least one invoice exists).
5. Log into invoice-app (`:5174`) as `finadmin`. Click **Upload Invoice**.
   Enter an invoice number and the approved PR's code (e.g. `PR-3`) in
   "Purchase request #".
   - Expected (core integration): after a short lookup, a "Linked purchase
     request" indicator confirms the code resolved.
   - Expected (supplier auto-fill): the Supplier field switches from an
     editable text input to a read-only value pulled from the PR — try
     typing into it first if you want to see it get overridden.
   - Fill invoice sum `3000`, paid so far `3000`. Submit.
6. Back in pr-app, reopen `PR-3`.
   - Expected (core integration): "Linked invoices" lists the invoice you
     just created (number, status, sum).
   - Expected (reconciliation): next to "Linked invoices", `Invoiced
     $3000.00` and `Paid $3000.00`, both in normal (non-red) text — under
     the $5000 requested.
7. Upload a second invoice against the same PR: sum `3000`, paid `2500`.
8. Reopen `PR-3` once more.
   - Expected: **Invoiced** is now `$6000.00` and **Paid** is `$5500.00`,
     both over the $5000 requested — both render in red.

## Walkthrough — validation and failure modes

1. In invoice-app, create or edit an invoice with a PR code that doesn't
   exist (e.g. `PR-9999`). Expected: rejected with a visible error message
   ("Purchase request 'PR-9999' not found"), not silently accepted.
2. In the edit modal, type a bogus code into "Purchase request #" without
   saving. Expected: the linked-PR card shows "No purchase request found
   with this number," and the Supplier field stays editable (nothing to
   auto-fill from).
3. `docker compose stop invoice-app-back`, then reload a PR in pr-app.
   Expected: "Linked invoices" shows "Invoices unavailable right now" —
   not a crash, not a raw HTTP error (the endpoint still returns 200 with
   `available: false`).
4. `docker compose start invoice-app-back`, then `docker compose stop
   pr-app-back`. Try creating/editing an invoice with a valid PR code in
   invoice-app. Expected: rejected with a 503-flavored message (pr-app
   unreachable), not silently saved.
5. `docker compose start pr-app-back` to restore the stack.
6. Try creating a PR without a requested amount, or with `0`. Expected:
   rejected client-side (required field) and server-side (`422`, must be
   greater than `0`).

## API-level checks

Faster than the UI, useful for isolating a layer. Grab the shared key from
`docker-compose.yml` (`INTERNAL_API_KEY`, currently
`dev-internal-key-change-me`).

```bash
# pr-app's internal lookup (what invoice-app-back calls)
curl -i http://localhost:8001/internal/purchase-requests/by-code/PR-3 \
  -H "X-Internal-Api-Key: dev-internal-key-change-me"

# same, wrong key -> 401
curl -i http://localhost:8001/internal/purchase-requests/by-code/PR-3 \
  -H "X-Internal-Api-Key: wrong"

# invoice-app's internal filter (what pr-app-back calls)
curl -i "http://localhost:8002/internal/invoices?purchaseRequestNumber=PR-3" \
  -H "X-Internal-Api-Key: dev-internal-key-change-me"
```

The user-facing (cookie-authenticated) endpoints aren't designed to be
curl'd standalone — CORS/cookies are part of what's being exercised — so
drive those through the browser instead.

## Automated tests

```bash
# pr-app (uv-managed; in-memory SQLite, no Postgres needed)
cd pr-app/back && uv run pytest -q
# Expected: 11 passed

# invoice-app (Maven; H2 in-memory DB via @WebMvcTest/@MockBean, no Postgres needed)
cd invoice-app/back && mvn test
# Expected: 11 passed (across InvoiceApplicationTests, InvoiceControllerTests,
# InternalInvoiceControllerTests)
```

If your default JDK is newer than 21, Mockito/ByteBuddy in this Spring
Boot version (3.3.4) may fail with `Java XX is not supported by the
current version of Byte Buddy`. Point `JAVA_HOME` at a Java 17 or 21
install for the Maven run, e.g.:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 17) mvn test
```

## Further reading

- `docs/DESIGN.md` — the design note itself: interpretation, contracts,
  ownership, failure modes, testing strategy, trade-offs, roadmap.
