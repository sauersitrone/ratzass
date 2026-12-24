package de.simone.btree.combat;

import com.badlogic.gdx.ai.btree.annotation.TaskAttribute;

import bwapi.Order;
import de.simone.command.CombatCenter;
import de.simone.command.Squad;

public class RetreatTask extends CombatTask {

    @TaskAttribute
    public int seconds;

    @Override
    public void start() {
        super.start();
        Squad squad = getObject();
        squad.retreat();
    }

    @Override
    public Status execute() {
        if (!isTimeOut())
            return Status.RUNNING;

        // look over the shoulder if the squad left the enemy behind
        Squad squad = getObject();
        int firepower = CombatCenter.computeFirePower(squad);
        if (firepower > 0)
            return Status.SUCCEEDED;

        return getObject().getSquadOrder() == Order.Move ? Status.RUNNING : Status.SUCCEEDED;
    }
}
