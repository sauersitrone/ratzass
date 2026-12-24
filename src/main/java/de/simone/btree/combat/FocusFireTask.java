package de.simone.btree.combat;

import de.simone.command.Squad;

/**
 * select the closest enemy unit and issue an attack command to reduce the
 * enemy's firepower as fast as possible.
 */
public class FocusFireTask extends CombatTask {

    @Override
    public void start() {
        super.start();
        Squad squad = getObject();
        squad.focusFire();

    }

    @Override
    public Status execute() {
        if (!isTimeOut())
            return Status.RUNNING;

        return Status.SUCCEEDED;
    }
}
