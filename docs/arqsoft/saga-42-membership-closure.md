# Membership closure saga (issue #42)

Author: diogo. Rubric item: ARQSOFT 2.2 (the group has one student, who implements the stories of Students A, B and C).

This document describes how a librarian closes the membership of a reader and disables the user account with one request, and how `lms-library-process` orchestrates the steps in lms-lendings, lms-readers and lms-authnusers (ADR 0007). The saga reuses the framework of #41 (`docs/arqsoft/saga-41-genre-consolidation.md` §4) without changes to it. The sequence view is `docs/arqsoft/views/seq-42-membership-closure.png`. Messaging conventions follow `docs/arqsoft/messaging.md`.

## 1. Process API

| Request | Role | Answer |
|---|---|---|
| `POST /api/v1/readers/{year}/{seq}/membership-closure` (no body) | `LIBRARIAN` | `200` saga completed; `409` saga rejected or compensated (with `failureReason` and, for active loans, `result.activeLoans`); `202` with `Location: /api/v1/operations/{sagaId}` when no outcome is known after 5 s; `400` when `{year}` or `{seq}` is not a number; `403` for other roles |
| `GET /api/v1/operations/{id}` | any authenticated user | `200` with the operation, `404` when unknown (#41) |

The reader number `{n}` of the issue has the form `year/seq`, so the path has two segments, like the v1 paths of the monolith (`/api/readers/{year}/{seq}`). The gateway already routes `/api/v1/**` to `lms-library-process` (`LegacyPathRoutingTest` lists this path).

Body of a `409` for a reader with active loans:

```json
{
  "operationId": "5b1e…",
  "type": "MembershipClosure",
  "status": "COMPENSATED",
  "step": "SuspendLending",
  "result": {"readerNumber": "2026/7", "userId": null, "activeLoans": ["2026/10"]},
  "failureReason": "Reader 2026/7 has active loans"
}
```

On success `result.userId` holds the account that was disabled.

## 2. Steps and compensation

```mermaid
sequenceDiagram
  participant P as lms-library-process
  participant L as lms-lendings
  participant R as lms-readers
  participant U as lms-authnusers
  P->>L: SuspendLending
  alt reader has active loans
    L-->>P: LendingSuspensionRejected {activeLoans}
    Note over P: COMPENSATED, 409
  else suspended
    L-->>P: LendingSuspended
    P->>R: CloseMembership
    alt rejected (unknown reader, membership not ACTIVE) or fails 3 times
      R-->>P: CommandRejected / CommandFailed
      P->>L: ResumeLending
      L-->>P: LendingResumed
      Note over P: COMPENSATED, 409
    else closed
      R-->>P: MembershipClosed {userId}
      R--)R: readers.reader.status-changed (CLOSED)
      P->>U: DisableUser {username = userId}
      alt disabled
        U-->>P: UserDisabled
        Note over P: COMPLETED, 200
      else rejected (unknown account) or fails 3 times
        U-->>P: CommandRejected / CommandFailed
        P->>R: ReopenMembership
        R-->>P: MembershipReopened
        R--)R: readers.reader.status-changed (ACTIVE)
        P->>L: ResumeLending
        L-->>P: LendingResumed
        Note over P: COMPENSATED, 409
      end
    end
  end
```

| Step | Data owner | Local transaction | Compensation |
|---|---|---|---|
| `SuspendLending` | lms-lendings | Locks the reader replica (`SELECT … FOR UPDATE`), lists the outstanding lendings of the reader and, when there are none, sets `reader_replica.lending_suspended`; otherwise answers `LendingSuspensionRejected` with the lending numbers. An unknown or already suspended reader is answered with `CommandRejected` | `ResumeLending` |
| `CloseMembership` | lms-readers | `ACTIVE` → `CLOSED`; publishes `ReaderStatusChanged` | `ReopenMembership` |
| `DisableUser` | lms-authnusers | Sets `enabled = false` on the account; Spring Security then refuses the login with `401` | none (last step) |
| `ReopenMembership` | lms-readers | `CLOSED` → `ACTIVE`; publishes `ReaderStatusChanged`; an `ACTIVE` membership is answered without change, so a resend is safe | — |
| `ResumeLending` | lms-lendings | Clears `lending_suspended` | — |

`SuspendLending` removes the race between the check and the closure. `POST /api/lendings` reads the reader replica with the same row lock, so a lending and a suspension of the same reader are serialized: either the lending commits first and the suspension is rejected with that lending, or the suspension commits first and the lending is refused with `Lending is suspended for reader …`. The suspension is the soft state of ADR 0007: it blocks new loans while the membership is being closed and stays in place after the closure. The `CLOSED` status reaches the replica later through `ReaderStatusChanged`, and a refresh from an event never clears the suspension.

The loan history is not changed by any step: the lendings of a closed reader stay readable through `GET /api/lendings/{year}/{seq}` and the reports.

## 3. Messages

All commands and replies go through `lms.commands` and the outbox of the sender; the correlation id is the saga id.

| Message | Routing key | Sender → consumer queue | Payload |
|---|---|---|---|
| `SuspendLending`, `ResumeLending` | `lendings.reader.suspend`, `lendings.reader.resume` | process → `lendings.suspensions` | `readerNumber` |
| `CloseMembership`, `ReopenMembership` | `readers.membership.close`, `readers.membership.reopen` | process → `readers.memberships` | `readerNumber` |
| `DisableUser` | `users.account.disable` | process → `authnusers.account-status` | `username` |
| `LendingSuspended`, `LendingResumed` | `process.replies` | lms-lendings → `process.replies` | `readerNumber` |
| `LendingSuspensionRejected` | `process.replies` | lms-lendings → `process.replies` | `command`, `reason`, `readerNumber`, `activeLoans` |
| `MembershipClosed`, `MembershipReopened` | `process.replies` | lms-readers → `process.replies` | `readerNumber`, `userId`, `status` |
| `UserDisabled` | `process.replies` | lms-authnusers → `process.replies` | `username` |
| `CommandRejected` | `process.replies` | each participant → `process.replies` | `command`, `reason` (unknown reader or account, lending already suspended, membership not `ACTIVE`) |
| `CommandFailed` | `process.replies` | lms-readers, lms-authnusers → `process.replies` | `command`, `reason` (the handler failed 3 times; the command also goes to `<queue>.dlq`) |

`LendingSuspensionRejected` is a reply of its own and not a `CommandRejected`, because it carries the active loans that the librarian needs. The saga handles it in `onReply`, so the dispatcher of #41 is not changed.

Event on `lms.events`, consumed by `lendings.replicas` (already bound to `readers.reader.*` since #39):

| Event | Routing key | Payload | Published when |
|---|---|---|---|
| `ReaderStatusChanged` | `readers.reader.status-changed` | `readerNumber`, `userId`, `fullName`, `phoneNumber`, `status`, `version` | `CloseMembership` and `ReopenMembership` change the status |

lms-authnusers had only the consumer part of the messaging kit (#39). It now has the outbox (`Outbox`, `OutboxMessage`, `OutboxRepository`, `OutboxPoller`, `OutboxRelay`) and the `CommandFailureRecoverer` of lms-readers, copied unchanged, so that its replies leave in the same transaction as the account change. The recoverer also applies to `CreateReaderAccount`: after 3 failures that command still goes to `authnusers.accounts.dlq`, and the `CommandFailed` reply it sends is ignored by the orchestrator because its correlation id is not a saga id.

## 4. Contracts

The message pacts follow `docs/arqsoft/contracts.md`. `lms-library-process` becomes a pacticipant: provider of the commands and consumer of the replies. `infra/contracts/arq-pacts.sh` includes it in the consumers, the providers (`LibraryProcessBrokerContractVerification`) and `can-i-deploy`.

| Message | Producer (provider) | Consumer | Consumer test | Provider code under test |
|---|---|---|---|---|
| `SuspendLending`, `ResumeLending` | lms-library-process | lms-lendings | `SuspensionCommandsContractTest` | `MembershipClosureSaga.start`, `onFailure` |
| `CloseMembership`, `ReopenMembership` | lms-library-process | lms-readers | `MembershipCommandsContractTest` | `MembershipClosureSaga.onReply`, `onFailure` |
| `DisableUser` | lms-library-process | lms-authnusers | `AccountStatusCommandsContractTest` | `MembershipClosureSaga.onReply` |
| `LendingSuspended`, `LendingSuspensionRejected`, `LendingResumed` | lms-lendings | lms-library-process | `LendingRepliesContractTest` | `LendingSuspensionServiceImpl` |
| `MembershipClosed`, `MembershipReopened` | lms-readers | lms-library-process | `MembershipRepliesContractTest` | `MembershipServiceImpl` |
| `UserDisabled` | lms-authnusers | lms-library-process | `AccountRepliesContractTest` | `AccountDisablingService` |
| `ReaderStatusChanged` | lms-readers | lms-lendings | `ReaderEventsContractTest` | `MembershipServiceImpl.close` |

The reply consumer tests hand the example message to the real `SagaReplyListener`, `SagaReplyDispatcher` and `MembershipClosureSaga`, and check the next command or the final status. The provider of the commands (`LibraryProcessContractTest`) drives `MembershipClosureSaga` with the real `SagaMessaging` and `Outbox` and returns the envelope of the `outbox` row. No HTTP pact is added: the pacts of #44 cover the system APIs behind the gateway, and the process API is covered by `MembershipClosureControllerTest` and the demonstration.

## 5. Evidence

| Item | Location |
|---|---|
| Orchestrator: happy path, active loans, rejection, compensation in reverse order, replies and failures for another step, failed compensation (unit) | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/membershipclosure/services/MembershipClosureSagaTest.java` |
| API: 200, 409 with the active loans, 202 with `Location`, 403, 400 | `…/membershipclosure/api/MembershipClosureControllerTest.java` |
| Orchestrator against PostgreSQL and RabbitMQ | `services/lms-library-process/src/test/java/pt/psoft/g1/psoftg1/messaging/MembershipClosureSagaIntegrationTest.java` |
| lms-lendings: suspension, rejection with the loans, lending refused while suspended, resume (unit and Testcontainers) | `services/lms-lendings/src/test/java/pt/psoft/g1/psoftg1/lendingmanagement/services/LendingSuspensionServiceImplTest.java`, `…/model/replica/ReaderReplicaTest.java`, `…/services/LendingServiceImplTest.java`, `…/messaging/LendingSuspensionIntegrationTest.java` |
| lms-readers: close, reopen, rejection, `ReaderStatusChanged` (unit and Testcontainers) | `services/lms-readers/src/test/java/pt/psoft/g1/psoftg1/readermanagement/services/MembershipServiceImplTest.java`, `…/model/ReaderDetailsTest.java`, `…/messaging/MembershipIntegrationTest.java` |
| lms-authnusers: disable, unknown account, login refused with `401` after `DisableUser` (unit and Testcontainers) | `services/lms-authnusers/src/test/java/pt/psoft/g1/psoftg1/usermanagement/services/AccountDisablingServiceTest.java`, `…/messaging/AccountStatusIntegrationTest.java` |
| Message pacts | §4; pact files in `services/<provider>/src/test/resources/pacts/` |
| Demonstration on `lms-arq`: rejection with an active loan, happy path (login `401`, new loan refused, loan history `200`), compensation with an account that lms-authnusers does not know | `services/lms-gateway/scripts/membership-closure.sh`; results in `docs/arqsoft/raw/stories/42/<date>-<sha>/` |
| Demonstration runs of 30 December 2026 | `docs/arqsoft/raw/stories/42/2026-12-30-68a3d16/`, `docs/arqsoft/raw/stories/42/2026-12-30-7f75b3c/` (deployed code) |

`./mvnw verify` with Testcontainers: lms-lendings 293, lms-readers 128, lms-library-process 99, lms-authnusers 66 tests (after the merge of `main`), no failure. For lms-authnusers the Checkstyle (132) and PMD (33) counts are equal to those before the change, and the mutation score of the model classes stays at 67 % (threshold 66 %).

### 5.1 Results on `7f75b3c`

| Case | Answer | Outcome |
|---|---|---|
| Reader with an active loan | `409` in 0.8 s, `COMPENSATED` at `SuspendLending`, `activeLoans` = `["2026/36"]` | Membership `ACTIVE`, lending not suspended, account enabled |
| Reader with a returned loan | `200` in 1.9 s, `COMPLETED` | Membership `CLOSED`, lending suspended, account disabled; login `401`; new loan `403`; loan history `GET /api/lendings/2026/37` `200` |
| `DisableUser` rejected: the account is renamed in `users-db` during the request | `409` in 2.5 s, `COMPENSATED` | `ReopenMembership` and `ResumeLending` ran: membership `ACTIVE`, lending not suspended; after the rename is undone the account is enabled and the login answers `200` |

Acceptance of #42: met. After the compensation the script lends `9789723716160` to the reader; the lending is refused because lms-books kept the only copy `LENT` after the happy-path lending was created and returned within one second. This was a defect of the copy status, not of the saga. It is fixed in `aa005c3` and `48d2ee5` (`messaging.md` §8).

The demonstration first paused `users-db` for the compensation case. In the run on `4d92188` Swarm stopped the lms-authnusers replicas during the pause, the interrupted `DisableUser` was answered with `CommandFailed`, and the saga compensated; the redelivered command then disabled the account at 05:14:21, one second after the compensation (`UserDisabled` in the outbox of lms-authnusers). The reader ended with an `ACTIVE` membership and a disabled account. Commit `dad423d` requeues an interrupted command, and commit `67f0cf0` makes the compensation case use an unknown account (`CommandRejected`), which is deterministic.

## 6. Known limits

- A failure of `ReopenMembership` or `ResumeLending` after its retries is logged and leaves the saga in `COMPENSATING`; it needs manual recovery. Both steps are idempotent, so a resend is safe.
- lms-lendings does not report technical failures with `CommandFailed`. When `SuspendLending` or `ResumeLending` fails 3 times, the command goes to `lendings.suspensions.dlq` and the operation stays `202` until an operator acts.
- While a participant is stopped, its command waits in its queue; the operation stays `202` and resumes after recovery (risk R3 of the ADD), with no time-out compensation. With the database of lms-authnusers paused, each of the 3 attempts of `DisableUser` waits for the connection time-out of the pool (30 s), so the compensation starts after about 95 s.
- A suspended reader that is not closed (for example while the saga waits for lms-readers) cannot borrow. This is intended: the suspension is the reservation of the saga.
- The JWT of a disabled account stays valid until it expires; only new logins are refused. Revoking issued tokens is out of scope.
- Two closures of the same reader are serialized by the row lock of `SuspendLending`; the second one finds the lending already suspended and is rejected at step 1, so its compensation cannot resume the lending of the first one.
