package de.simone.command;

import bwapi.Position;
import de.simone.command.CombatCenter.RequestName;
import de.simone.command.StarCraftConstants.OrderStatus;

public class CombatRequest {
    public RequestName request = RequestName.Unknown;
    public String requester = "";
    public int cycle = RBWListener.game.getFrameCount();

    // the status field should only be changed by Task classes
    public OrderStatus status = OrderStatus.Queued;

    public String message = "";
    public Position position = null;

    @SuppressWarnings("unused")
    private CombatRequest() {
        //
    }

    public CombatRequest(Squad squad, RequestName request, Position position) {
        this(squad.squadID, request, position);
    }
    
    public CombatRequest(String requester, RequestName request, Position position) {
        this.request = request;
        this.requester = requester;
        this.position = position;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null || getClass() != obj.getClass())
            return false;
        CombatRequest other = (CombatRequest) obj;
        return requester.equals(other.requester) &&
               request == other.request &&
               position.equals(other.position);
    }
}
