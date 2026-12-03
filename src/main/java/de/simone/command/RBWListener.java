package de.simone.command;

import java.time.LocalDateTime;
import java.util.List;

import com.badlogic.gdx.ai.GdxAI;

import bwapi.BWClient;
import bwapi.Color;
import bwapi.DefaultBWListener;
import bwapi.Flag;
import bwapi.Game;
import bwapi.Player;
import bwapi.Race;
import bwapi.Text;
import bwapi.TilePosition;
import bwapi.Unit;
import bwapi.UnitType;
import bwem.BWEM;
import bwem.BWMap;
import de.simone.Config;
import de.simone.command.InformationCenter.Defence;

public class RBWListener extends DefaultBWListener {

    public static BWClient bwClient;
    public static Game game;
    public static LocalDateTime startTime;
    // public static BWEM bwem;
    public static BWMap bwMap;
    public static int currentMinerals = 0;
    public static int currentGas = 0;
    public static int currentSupplyTotal = 0;
    public static int currentSupplyUsed = 0;
    public static int currentSupplyLeft = 0;
    public static int codeSpeed;
    public static boolean isPaused = false;
    public static Command lastCommand;

    private static Command lastPaintedCommand;
    private static double lastTick;
    private static double gameSeconds;

    private RBWListener() {
        bwClient = new BWClient(this);
        bwClient.startGame();
    }

    public static void init() {
        new RBWListener();
    }

    @Override
    public void onStart() {
        game = bwClient.getGame();
        startTime = LocalDateTime.now();
        // TODO: remove. i want devellop my api the most realistic way possible
        // game.setRevealAll(!Config.fogOfWar);
        // if (Config.fogOfWar)
        //     game.enableFlag(Flag.CompleteMapInformation);

        if (Config.userInput)
            game.enableFlag(Flag.UserInput);

        BWEM bwem = new BWEM(game);
        bwem.initialize();
        bwMap = bwem.getMap();
        bwMap.assignStartingLocationsToSuitableBases();
    }

    @Override
    public void onFrame() {
        Player self = game.self();
        game.setLocalSpeed(Config.speed);
        gameSeconds = game.getFrameCount() / 23.81;
        if (isPaused)
            game.pauseGame();
        else
            game.resumeGame();

        // update current resources
        currentGas = self.gas();
        currentMinerals = self.minerals();
        currentSupplyTotal = (int) self.supplyTotal(Race.Terran) / 2;
        currentSupplyUsed = (int) self.supplyUsed(Race.Terran) / 2;
        currentSupplyLeft = currentSupplyTotal - currentSupplyUsed;

        if(Config.autoCamera)
            CameraModule.onFrame();

        // test autocamera parameter
        if (Config.autoCamera && lastCommand != null && lastCommand != lastPaintedCommand
                && (lastCommand.position != null || lastCommand.tilePosition != null)) {

            if (lastCommand.position != null)
                game.setScreenPosition(lastCommand.position);

            if (lastCommand.tilePosition != null)
                game.setScreenPosition(lastCommand.tilePosition.toPosition());

            lastPaintedCommand = lastCommand;
        }

        List<Defence> defences = InformationCenter.getBunkerLocations();
        if(!defences.isEmpty()) {
            for (Defence defence : defences) {
                TilePosition tilePosition = defence.tilePosition();
                int left = tilePosition.x * TilePosition.SIZE_IN_PIXELS;
                int top = tilePosition.y * TilePosition.SIZE_IN_PIXELS;
                int right = left + defence.unitType().tileWidth() * TilePosition.SIZE_IN_PIXELS;
                int bottom = top + defence.unitType().tileHeight() * TilePosition.SIZE_IN_PIXELS;
                Color color = RBWListener.game.self().getColor();                
                RBWListener.game.drawBoxMap(left, top, right, bottom, color);
                RBWListener.game.drawTextMap(left, top, tilePosition.x + "," + tilePosition.y, Text.Blue);
            }
        }

        if (Config.autoCamera && lastCommand != null && lastCommand.tilePosition != null) {
            // The target tilePosition is a build footprint’s top-left tile.
            TilePosition tilePosition = lastCommand.tilePosition;
            UnitType unitType = lastCommand.unitType;
            int left = tilePosition.x * TilePosition.SIZE_IN_PIXELS;
            int top = tilePosition.y * TilePosition.SIZE_IN_PIXELS;
            int right = left + unitType.tileWidth() * TilePosition.SIZE_IN_PIXELS;
            int bottom = top + unitType.tileHeight() * TilePosition.SIZE_IN_PIXELS;
            Color color = RBWListener.game.self().getColor();
            RBWListener.game.drawBoxMap(left, top, right, bottom, color);
        }

        // RBWListener.game.drawText(CoordinateType.Screen, 8, 16, "FPS: " +
        // game.getFPS(), Text.Blue);

        // heartbeat for all departments and squads
        if (gameSeconds - lastTick >= 0.1) {
            long t1 = System.currentTimeMillis();
            float deltaTime = (float) (gameSeconds - lastTick);
            GdxAI.getTimepiece().update(deltaTime);
            lastTick = gameSeconds;

            UnitsCenter.heartBeat();
            InformationCenter.heartBeat();
            LogisticCenter.heartBeat();
            CommandQueue.dispatchCommands();
            LogisticCenter.behaviorTree.step();

            List<Squad> squads = UnitsCenter.getSquads();
            for (Squad squad : squads) {
                squad.updateStatus();
                if (squad.isAlive())
                    squad.behaviorTree.step();
            }

            long t2 = System.currentTimeMillis();
            codeSpeed = (int) (t2 - t1);
        }
    }

    /**
     * Called only when a building construction or unit training cycle completely
     * finishes.
     */
    @Override
    public void onUnitComplete(Unit unit) {
        LogisticCenter.onUnitComplete(unit);
        UnitsCenter.onUnitComplete(unit);
    }

    /**
     * Executed when a unit's health hits zero and it dies
     */
    @Override
    public void onUnitDestroy(Unit unit) {
        UnitsCenter.onUnitDestroy(unit);
    }

    /**
     * Fired the exact frame a unit becomes visible inside your fog of war.
     */
    @Override
    public void onUnitDiscover(Unit unit) {
        UnitsCenter.onUnitDiscover(unit);
    }
    
    @Override
    public void onUnitCreate(Unit unit) {
        LogisticCenter.onUnitCreate(unit);
    }
}