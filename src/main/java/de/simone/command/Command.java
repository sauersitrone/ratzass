package de.simone.command;

import bwapi.Position;
import bwapi.TechType;
import bwapi.TilePosition;
import bwapi.UnitCommandType;
import bwapi.UnitType;
import bwapi.UpgradeType;
import de.simone.command.StarCraftConstants.Cause;
import de.simone.command.StarCraftConstants.OrderStatus;

public class Command {
    public int id = StarCraftConstants.getNextId();

    // unit that must execute this commmand 
    public int unitId = -1;

    // represents the target unit for the actions that unitId must execute (eg.
    // attack, repair, follow, etc.)
    public int targetId = -1;

    // it is responsability of commandQueue set to false if something whet wrong.
    // see commandQueue.logFail():
    public OrderStatus status = OrderStatus.Queued;

    // optional message to provide more information about the command execution
    public Cause cause = Cause.None;

    public String message;
    public UnitCommandType order = UnitCommandType.Unknown;
    public UnitType unitType = UnitType.None;
    public TechType techType = TechType.None;
    public UpgradeType upgradeType = UpgradeType.None;
    public Position position = null;
    public TilePosition tilePosition = null;
    public int trys;
    public Long lastTrys;

    @SuppressWarnings("unused")
    private Command() {
        //
    }

    public Command(UnitCommandType order, UnitType unitType) {
        this(order, -1, -1, null);
    }

    public Command(UnitCommandType order, int unitId, Position position) {
        this(order, unitId, -1, position);
    }

    public Command(UnitCommandType order, int unitId, int targetUnitId, Position position) {
        this.order = order;
        this.unitId = unitId;
        this.targetId = targetUnitId;
        this.position = position;
    }

    @Override
    public String toString() {
        return order + " " + unitType;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == null || getClass() != obj.getClass())
            return false;
        return ((Command) obj).id == this.id;
    }

}
