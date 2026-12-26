---- MODULE TimeDelay ----
\* Minimal formal specification of HaltNow's Time Delay state machine:
\* one app rule (BLOCKED / LIMITED / ALLOWED), a mutable Time Delay,
\* waiting changes, Cancel, and discrete time progression.

EXTENDS Integers, FiniteSets

CONSTANTS
  MaxDelay, \* Upper bound for the Time Delay in the model (e.g. 2)
  MaxTime   \* Upper bound for the discrete clock in the model (e.g. 5)

VARIABLES
  rule,         \* In-force app rule: "ALLOWED", "LIMITED", or "BLOCKED"
  delay,        \* In-force Time Delay: 0..MaxDelay
  pendingRule,  \* 0-or-1-element set holding the waiting rule change
  pendingDelay, \* 0-or-1-element set holding the waiting delay decrease
  now           \* Current discrete clock: 0..MaxTime

vars == <<rule, delay, pendingRule, pendingDelay, now>>

Rules == {"ALLOWED", "LIMITED", "BLOCKED"}
Delays == 0..MaxDelay
Times == 0..MaxTime

Rank(r) ==
  CASE r = "ALLOWED" -> 0
    [] r = "LIMITED" -> 1
    [] r = "BLOCKED" -> 2

Looser(old, new) == Rank(new) < Rank(old)

PendingRecord(Values) ==
  [target : Values, createdAt : Times, appliesAt : 0..(MaxTime + MaxDelay), wait : 1..MaxDelay]

The(S) == CHOOSE x \in S : TRUE

\* ---- Initial state ---------------------------------------------------------

Init ==
  /\ rule \in Rules
  /\ delay \in Delays
  /\ pendingRule = {}
  /\ pendingDelay = {}
  /\ now = 0

\* ---- User actions ----------------------------------------------------------

\* Submitting a rule edit: tightening (or delay = 0) applies immediately and
\* cancels any waiting rule edit; loosening queues with the delay in force now.
RequestRule(r) ==
  /\ IF Looser(rule, r) /\ delay > 0
     THEN /\ rule' = rule
          /\ pendingRule' = {[target |-> r, createdAt |-> now, appliesAt |-> now + delay, wait |-> delay]}
     ELSE /\ rule' = r
          /\ pendingRule' = {}
  /\ UNCHANGED <<delay, pendingDelay, now>>

\* Changing the Time Delay: increasing (or delay = 0) applies immediately and
\* cancels any waiting decrease; decreasing waits for the delay in force now.
RequestDelay(d) ==
  /\ IF d < delay /\ delay > 0
     THEN /\ delay' = delay
          /\ pendingDelay' = {[target |-> d, createdAt |-> now, appliesAt |-> now + delay, wait |-> delay]}
     ELSE /\ delay' = d
          /\ pendingDelay' = {}
  /\ UNCHANGED <<rule, pendingRule, now>>

\* Cancelling a waiting change in Waiting changes.
CancelRule ==
  /\ pendingRule /= {}
  /\ pendingRule' = {}
  /\ UNCHANGED <<rule, delay, pendingDelay, now>>

CancelDelay ==
  /\ pendingDelay /= {}
  /\ pendingDelay' = {}
  /\ UNCHANGED <<rule, delay, pendingRule, now>>

\* ---- Time progression ------------------------------------------------------

\* Clock advances by 1 unit; any pending changes now due apply automatically.
Tick ==
  /\ now < MaxTime
  /\ LET nextNow == now + 1
         ruleDue == pendingRule /= {} /\ The(pendingRule).appliesAt <= nextNow
         delayDue == pendingDelay /= {} /\ The(pendingDelay).appliesAt <= nextNow
     IN /\ now' = nextNow
        /\ rule' = IF ruleDue THEN The(pendingRule).target ELSE rule
        /\ pendingRule' = IF ruleDue THEN {} ELSE pendingRule
        /\ delay' = IF delayDue THEN The(pendingDelay).target ELSE delay
        /\ pendingDelay' = IF delayDue THEN {} ELSE pendingDelay

\* Stuttering step once the bounded time horizon is reached (keeps deadlock detection active).
Done ==
  /\ now = MaxTime
  /\ UNCHANGED vars

Next ==
  \/ \E r \in Rules : RequestRule(r)
  \/ \E d \in Delays : RequestDelay(d)
  \/ CancelRule
  \/ CancelDelay
  \/ Tick
  \/ Done

Spec == Init /\ [][Next]_vars

\* ---- Invariants (must hold in EVERY reachable state) -----------------------

TypeOK ==
  /\ rule \in Rules
  /\ delay \in Delays
  /\ now \in Times
  /\ pendingRule \subseteq PendingRecord(Rules)
  /\ Cardinality(pendingRule) <= 1
  /\ pendingDelay \subseteq PendingRecord(Delays)
  /\ Cardinality(pendingDelay) <= 1

\* Every queued change genuinely loosens the current state and has not expired yet.
PendingValid ==
  /\ \A p \in pendingRule :
        /\ Looser(rule, p.target)
        /\ p.appliesAt = p.createdAt + p.wait
        /\ p.appliesAt > now
  /\ \A p \in pendingDelay :
        /\ p.target < delay
        /\ p.appliesAt = p.createdAt + p.wait
        /\ p.appliesAt > now

\* ---- Action properties (must hold on EVERY transition) ---------------------

\* No user action (without time passing) can ever loosen rule or lower delay while delay > 0.
NoImmediateLoosening ==
  [][(now' = now /\ delay > 0) => (Rank(rule') >= Rank(rule) /\ delay' >= delay)]_vars

\* Whenever rule loosens or delay drops, the full delay recorded at request time has elapsed.
DelayRespected ==
  [][ /\ (Rank(rule') < Rank(rule) /\ delay > 0) =>
           (pendingRule /= {} /\ now' >= The(pendingRule).createdAt + The(pendingRule).wait)
      /\ (delay' < delay /\ delay > 0) =>
           (pendingDelay /= {} /\ now' >= The(pendingDelay).createdAt + The(pendingDelay).wait)
    ]_vars

====
