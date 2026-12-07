package de.simone.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import bwapi.Order;
import bwapi.Pair;
import bwapi.TechType;
import bwapi.Unit;
import bwapi.UnitType;
import bwapi.UpgradeType;
import de.simone.command.StarCraftConstants.Cause;

/**
 * Manages and tracks all units, unit events, and combat squads.
 * Provides access to friendly units and notifies listeners about unit
 * event updates.
 */
public class UnitsCenter {
    public record Trainer(Unit unit, Cause cause) {
    }

    private static ArrayList<Squad> squads = new ArrayList<Squad>();
    private static Map<Integer, DogTag> dogTags = new TreeMap<>();
    private static List<UnitsCenterListener> listeners = new ArrayList<>();
    private static Random random = new Random();

    public static void addListener(UnitsCenterListener listener) {
        listeners.add(listener);
    }

    /**
     * Call by RBWListener on every x frames.
     */
    public static void heartBeat() {
        // List<Unit> units = RBWListener.game.getAllUnits();

        // put a call for support if the base is under attack
        Unit unitUnderAttack = isBaseUnderAttack();
        if (unitUnderAttack != null) {
            CombatCenter.requestSupport(unitUnderAttack.getType().toString(), unitUnderAttack.getPosition());
        }

        // remove dead squads
        squads.removeIf(s -> !s.isAlive());

        listeners.forEach(l -> l.personalUpdated(getDogTags()));
    }

    public static void onUnitComplete(Unit unit) {
        if (RBWListener.game.self().isEnemy(unit.getPlayer()))
            return;

        DogTag tag = new DogTag(unit);
        dogTags.put(tag.unit.getID(), tag);
        // listeners.forEach(l -> l.updatePersonal(getDogTags()));
    }

    public static void onUnitDiscover(Unit unit) {
        if (RBWListener.game.self().isEnemy(unit.getPlayer()))
            return;

        DogTag tag = new DogTag(unit);
        dogTags.put(tag.unit.getID(), tag);
        // listeners.forEach(l -> l.updatePersonal(getDogTags()));
    }

    public static void onUnitDestroy(Unit unit) {
        if (RBWListener.game.self().isEnemy(unit.getPlayer()))
            return;

        DogTag tag = dogTags.get(unit.getID());
        if (tag != null)
            dogTags.remove(unit.getID());

        // listeners.forEach(l -> l.updatePersonal(getDogTags()));
    }

    /**
     * Get all dog tags of all completely built friendly units.
     * 
     * @return - the units
     */
    public static List<DogTag> getDogTags() {
        List<DogTag> dogTags2 = dogTags.values().stream().filter(d -> d.unit.isCompleted()).toList();
        return dogTags2;
    }

    /**
     * Get all dog tags of friendly units of the specified unit type.
     * 
     * @param unitType - the unit type
     * @return - the units
     */
    public static List<DogTag> getDogTags(UnitType unitType) {
        return getDogTags().stream().filter(u -> u.unitType == unitType).toList();
    }

    //
    public static DogTag getDogTag(UnitType unitType) {
        List<DogTag> units = getDogTags(unitType);
        if (!units.isEmpty())
            return units.getFirst();

        return null;
    }

    public static void addSquad(Squad squad) {
        squads.add(squad);
    }

    public static List<Squad> getSquads() {
        return new ArrayList<>(squads);
    }

    /**
     * Get the largest squad that has size less than or equal to the given size.
     * 
     * @param size - the size
     * @return the squad
     */
    public static Squad getSquads(int size) {
        List<Squad> squads = getSquads();
        if (squads.isEmpty()) {
            return null;
        }
        // reverse
        squads.sort((s1, s2) -> Integer.compare(s2.getSquadUnits().size(), s1.getSquadUnits().size()));

        squads.removeIf(s -> s.getSquadUnits().size() > size);
        return squads.isEmpty() ? null : squads.get(0);
    }

    //
    public static List<DogTag> getSquadUnits(String squadID) {
        List<DogTag> list = getDogTags();
        return list.stream().filter(u -> u.squadID.equals(squadID)).toList();
    }

    public static Unit getUnit(UnitType... unitTypes) {
        for (UnitType unitType : unitTypes) {
            Unit unit = getUnit(unitType);
            if (unit != null)
                return unit;
        }
        return null;
    }

    /**
     * Resolves a trainer unit for the given unit type. The trainer object
     * containing
     * the unit who trains the given unit type and the cause if no suitable trainer
     * is found.
     *
     * @param unitType - the unit
     * @return the trainer
     */
    public static Trainer resolveTrainer(UnitType unitType) {
        Trainer trainer = null;
        Pair<UnitType, Integer> whatBuilds = unitType.whatBuilds();

        List<Unit> units = new ArrayList<>(UnitsCenter.getUnits(whatBuilds.getKey()));
        if (units.isEmpty()) {
            trainer = new Trainer(null, Cause.No_Facility_Available);
            return trainer;
        }

        units.removeIf(u -> u.isTraining() && u.getTrainingQueueCount() == 5);
        if (units.isEmpty()) {
            trainer = new Trainer(null, Cause.Trainer_Full);
            return trainer;
        }

        Unit unit = units.isEmpty() ? null : units.get(random.nextInt(units.size()));
        trainer = new Trainer(unit, Cause.None);
        return trainer;
    }

    public static Unit resolveResearch(TechType techType) {
        UnitType unitType = techType.whatResearches();
        Unit trainer = UnitsCenter.getUnit(unitType);
        return trainer;
    }

    public static Unit resolveUpgrade(UpgradeType upgradeType) {
        UnitType unitType = upgradeType.whatUpgrades();
        Unit trainer = UnitsCenter.getUnit(unitType);
        return trainer;
    }

    /**
     * Returns a random unit of the specified type. the randomization is used to
     * avoid that the same unit is always used for the same task.
     * 
     * @param unitType - the type
     * @return the unit
     */
    public static Unit getUnit(UnitType unitType) {
        List<Unit> units = getUnits(unitType);
        int r = random.nextInt(units.size());
        if (units.isEmpty())
            return null;
        Unit unit = units.get(r);
        return unit;
    }

    public static List<Unit> getUnits(UnitType unitType) {
        List<Unit> units = getUnits();
        List<Unit> units2 = units.stream().filter(u -> u.getType() == unitType).toList();
        return units2;
    }

    /**
     * Get a list of all units controlled by the player. the method returns only
     * units that are completed
     * 
     * @return the list
     */
    public static List<Unit> getUnits() {
        boolean isEnemy = RBWListener.game.self().isEnemy(RBWListener.game.self());
        List<Unit> units = RBWListener.game.getAllUnits().stream()
                .filter(u -> !isEnemy && u.isCompleted()).toList();
        return units;
    }

    public static List<Unit> getFreeUnits() {
        List<Unit> units = getUnits();
        List<Unit> dogTags = getDogTags().stream().filter(d -> !"".equals(d.squadID)).map(d -> d.unit).toList();
        units = units.stream().filter(u -> !dogTags.contains(u)).toList();
        return units;
    }

    /**
     * Get a free SCV that is idle and not currently executing any orders.
     * 
     * @return the scv
     */
    public static Unit getSCVForGather() {
        List<Unit> units = getUnits().stream()
                .filter(u -> u.getType() == UnitType.Terran_SCV && u.isIdle() && u.getOrder() != Order.None)
                .toList();
        if (units.isEmpty())
            return null;
        int r = random.nextInt(units.size());
        Unit unit = units.get(r);
        return unit;
    }

    public static List<Unit> getFreeTerranSCVs() {
        List<Unit> units = getFreeUnits().stream()
                .filter(u -> u.getType() == UnitType.Terran_SCV
                        && (u.isGatheringGas() || u.isGatheringMinerals() || u.isIdle()))
                .toList();
        return units;
    }

    public static Unit getFreeTerranSCV() {
        List<Unit> units = getFreeTerranSCVs();
        if (units.isEmpty())
            return null;

        int r = random.nextInt(units.size());
        Unit unit = units.get(r);
        return unit;
    }

    /**
     * Get the count of units of the specified type controlled by the player.
     * 
     * @param unitType - the type of unit
     * @return the count
     */
    public static int getUnitCount(UnitType unitType) {
        int count = (int) getUnits().stream().filter(u -> u.getType() == unitType).count();
        return count;
    }

    /**
     * Returns the closest unit from the given list to the specified unit.
     * 
     * @param units - the list of units
     * @param unit  - the reference unit
     * @return the closest unit
     */
    public static Unit getClosestUnit(List<Unit> units, Unit unit) {
        Unit closestUnit = null;
        for (Unit unit2 : units) {
            if (closestUnit == null
                    || unit2.getDistance(unit.getPosition()) < closestUnit.getDistance(unit.getPosition())) {
                closestUnit = unit2;
            }
        }
        return closestUnit;
    }

    public static Unit isBaseUnderAttack() {
        Unit unitUnderAttack = null;
        List<Unit> buildings = UnitsCenter.getUnits().stream()
                .filter(u -> u.getType().isBuilding() || u.getType() == UnitType.Terran_Command_Center)
                .toList();

        for (Unit building : buildings) {
            if (building.isUnderAttack()) {
                unitUnderAttack = building;
                break;
            }
        }
        return unitUnderAttack;
    }

}
