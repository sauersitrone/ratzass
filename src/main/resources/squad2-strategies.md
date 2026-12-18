# Squad 2 behavior tree: tactical doctrine

The tree defines reusable, tree-local tactical actions as named subtrees. These
compose existing project tasks; they are not new Java actions. The root repeats
a priority selector so urgent withdrawal takes precedence over combat and
patrol.

## Strategies

1. **Withdraw when outmatched.** `isDangerous` checks whether enemy firepower
   exceeds squad firepower. If so, `retreat` falls back toward the squad's
   previous tracked position.
2. **Assess before committing.** On enemy contact, the squad must pass
   `isFavorable` before it continues fighting or advances. Because the
   favorable check requires a strictly positive estimate, an equal or
   uncertain estimate also triggers withdrawal.
3. **Concentrate fire.** If the squad is already engaging, `focusFire` selects
   a target using the project's existing target-priority logic. If it cannot
   issue that focus-fire command, the selector can still try the attack
   approach.
4. **Advance under favorable conditions.** If the squad is not yet engaging
   but has the estimated advantage, it requests `AttackPosition` and
   attack-moves toward the detected enemy. If the request fails, the contact
   drill falls back to retreat instead of blindly pushing.
5. **Combat patrol.** With no contact, the squad attack-moves to an unexplored
   `PatrolPosition`, allowing it to cover ground and react to enemies
   encountered en route. If no patrol route is available, a one-second wait
   prevents repeated immediate requests.

## What this tree cannot do

The `.tree` language can compose imported tasks and define named subtrees, but
it cannot implement a new game command. The existing combat API has no
enemy-relative flank waypoint, unit splitting, cover, formation, or coordinated
multi-axis maneuver. Therefore, a genuine flank or bounding overwatch cannot
be created in this file alone; treating an unexplored patrol waypoint as a
flank would be misleading. Those actions need corresponding game-task support.

The firepower estimate is a coarse aggregate, not a model of range, armor,
terrain, unit counters, or casualties. Retreat also relies on previously
tracked positions, which are not guaranteed to be safe. These are conservative
heuristics rather than guarantees of a favorable result.
