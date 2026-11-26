# Functions ownership and safe deployment order

Two Functions codebases target the same Firebase project (`nextbench-a11ed`):

| Codebase | Source | Owner |
| --- | --- | --- |
| `default` (unlabelled) | `nextbench-1/functions/` (website repo) | website team — backend source of truth |
| `android-push` | `NEXTBENCH-wAPP/functions-android/` (this repo) | Android team — FCM delivery only |

## What is actually deployed (verified 2026-11-25)

Read with `firebase functions:list --project nextbench-a11ed` and
`gcloud functions list --project nextbench-a11ed --format="value(name,labels)"`.
The `firebase-functions-codebase` label is the authority on ownership.

`android-push` (label present): `registerAndroidPushToken`, `removeAndroidPushToken`,
`getAndroidPublicProfileStats`, `notifyAndroidOnNewMessage`.

`default` (no codebase label): everything else — `searchDiscovery`, `searchPublicUsers`,
`moderatePost`, `moderateReply`, `getDiscoveryFeed`, `getPublicProfile*`, `createNotification`,
`deletePostCascade`, invite/referral callables, `sendAuthOtpEmail`, `verifyAuthOtpEmail`, etc.

## Conflict found and fixed

`functions-android/src/index.ts` used to contain `export * from "./search"`, which exported:

- `searchDiscovery` (a simpler version than the website's: no block awareness, no ranking,
  no price parsing, no cursor),
- `indexUserOnWrite`, `indexPostOnWrite`, `indexProductOnWrite`, `indexClubOnWrite`
  (token triggers on the same documents the website's `index*SearchTokens` triggers write).

Deploying `android-push` would therefore either fail (duplicate function id) or overwrite the
website's `searchDiscovery` with the simpler one and double-index every document. The export and
`src/search.ts` were **removed**. `android-push` now exports only the four push functions, which is
the only thing the Android app needs from this repo.

## Deployed-state gaps that block search and account deletion

The deployed `default` codebase is **older than the website source**. Missing from the project:

| Function | Needed by | Effect today |
| --- | --- | --- |
| `indexUserSearchTokens`, `indexPostSearchTokens`, `indexProductSearchTokens`, `indexClubSearchTokens` | `searchDiscovery`, Android search | No document has `searchTokens`, so keyword search returns nothing for every client (rules also forbid clients writing the field). |
| `submitPost` (new) | website + Android post creation | Clients currently create posts directly. |
| `requestAccountDeletion` (new) | Android account deletion, `/delete-account` | The app's deletion callable does not exist, so in-app deletion fails with `not-found`. |
| `createProductReview`, `getRecommendedProducts` | app marketplace/product screens | Call fails as `not-found`. |
| `rateLimitReply` HTTP, `sendWeeklyDigest`, story notifiers, `aggregateSellerReputation` | website | Rate limiting/aggregation partially inactive. |

Deploying the website's current `default` codebase fixes all of these at once. It is a deploy, not a
code change, and it needs the website team + approval.

## Safe deployment order

Rules change the contract, so order matters:

1. **Functions (`default`)** — deploy first. `submitPost`, `requestAccountDeletion` and the token
   indexers appear; `moderatePost` starts promoting clean `pending` posts; nothing breaks because
   the old direct write is still allowed by the old rules.
2. **Backfill search tokens** — `node scripts/backfill-search-tokens.mjs --dry-run`, then without
   `--dry-run`. New writes are indexed by the triggers from step 1; existing documents need this
   pass or they stay unsearchable.
3. **Website** — deploy the build that calls `submitPost` (with a `pending` direct-write fallback,
   so it also works before step 1 completes).
4. **Firestore rules** — deploy `firestore.rules` last. After this point a client can no longer
   create an `approved` post, so any *stale* client (an old browser tab, an APK built before
   `submitPost`) will get `permission-denied` when it tries to approve its own post. Its direct
   write must be `pending`.
5. **Android app** — ship the build that calls `submitPost`. It is forward/backward compatible:
   callable first, `pending` direct write only when the callable is missing.

Never deploy `functions:android-push` as part of this order; it is independent.

## Verification (no secrets printed)

```bash
firebase functions:list --project nextbench-a11ed | grep -E "submitPost|requestAccountDeletion|indexPostSearchTokens"
gcloud functions list --project nextbench-a11ed --format="value(name,labels)" | grep android-push
```

Expected after step 1: `submitPost`, `requestAccountDeletion` and the four `index*SearchTokens`
functions are present and carry **no** `android-push` label.
