package de.simone.command;

import java.lang.foreign.Linker.Option;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.commons.lang3.tuple.ImmutablePair;

import com.badlogic.gdx.ai.btree.BehaviorTree;
import com.hstairs.ppmajal.transition.TransitionGround;
import bwapi.TechType;
import bwapi.Unit;
import bwapi.UnitType;
import bwapi.UpgradeType;
import de.simone.RUtils;
import de.simone.StarCraftException;
import de.simone.btree.Blackboard;
import de.simone.command.CommandQueue.ResourceType;
import de.simone.command.StarCraftConstants.Cause;
import de.simone.command.StarCraftConstants.OrderStatus;
import de.simone.command.StarCraftConstants.PlannedAction;

/**
 * Coordinates unit and building production together with resource gathering.
 * Uses a PDDL planner to create build orders that move the game toward the
 * desired state.
 */
public class LogisticCenter {
    public final static BehaviorTree<Blackboard> behaviorTree;
    public static Map<String, List<BuildOrder>> orders = new TreeMap<>();

    private static List<LogisticCenterListener> listeners = new ArrayList<>();
    private static List<BuildOrder> buildOrders = new ArrayList<>();
    private static ExecutorService executorService;
    private static long lastRepairCheck;
    private final static Map<UpgradeType, Integer> upgradeLevels = new TreeMap<>();
    private final static Map<TechType, Boolean> techTypes = new TreeMap<>();

    static {
        Blackboard blackboard = new Blackboard();
        behaviorTree = RUtils.getBehaviorTree("logistic.tree", blackboard);
        executorService = Executors.newSingleThreadExecutor();
        // for (UpgradeType upgradeType : UpgradeType.values()) {
        // upgradeLevels.putIfAbsent(upgradeType, 0);
        // }
        // for (TechType techType : TechType.values()) {
        // techTypes.putIfAbsent(techType, false);
        // }
    }

    public static void onUnitComplete(Unit unit) {
        // silent return if a enemy unit scaut my position
        if (unit.getPlayer().isEnemy(RBWListener.game.self()))
            return;

        Optional<BuildOrder> optional = buildOrders.stream()
                .filter(ba -> (ba.getStatus() == OrderStatus.Issued || ba.getStatus() == OrderStatus.Running)
                        && ba.unitType == unit.getType())
                .findFirst();

        if (optional.isPresent()) {
            BuildOrder order = optional.get();
            order.setStatus(OrderStatus.Completed);
        }
    }

    public static void onUnitCreate(Unit unit) {
        Optional<BuildOrder> optional = buildOrders.stream()
                .filter(ba -> ba.getStatus() == OrderStatus.Issued && ba.unitType == unit.getType())
                .findFirst();

        if (optional.isPresent()) {
            BuildOrder order = optional.get();
            order.setStatus(OrderStatus.Running);
        }
    }

    /**
     * perform/coordinate the necessary logistics actions. This method will:
     * - ensure that the SCVs are working
     * - check if there are any pending build or train orders
     * - start the next queued order if possible.
     * order if necessary.
     * - notify all registered listeners about the updated build orders.
     */
    public static void heartBeat() {
        /**
         * ensure all free SCVs are gathering resources
         */
        Unit unit = UnitsCenter.getSCVForGather();
        if (unit != null) {
            Unit refinery = UnitsCenter.getUnits().stream().filter(u -> u.getType() == UnitType.Terran_Refinery)
                    .findFirst().orElse(null);
            int gGas = (int) UnitsCenter.getUnits().stream()
                    .filter(u -> u.getType() == UnitType.Terran_SCV && u.isGatheringGas()).count();
            // at least 2 gathering gas
            if (gGas < StarCraftConstants.SCV_GATHERING_GAS && refinery != null) {
                CommandQueue.gather(unit, ResourceType.Gas);
            } else {
                CommandQueue.gather(unit, ResourceType.Mineral);
            }
        }

        /**
         * reparir damaged buildings.
         * this code is executed every x sec. to ensure time to previous repairs order
         * reach destination.
         */
        Long now = System.currentTimeMillis();
        if (now - lastRepairCheck >= 2000) {
            lastRepairCheck = now;
            List<Unit> units = UnitsCenter.getUnits();
            List<Unit> builds = units.stream().filter(u -> u.getType().isBuilding()).toList();
            List<Unit> damagedBuilds = builds.stream()
                    .filter(u -> u.getHitPoints() < u.getType().maxHitPoints() && !u.isBeingHealed())
                    .toList();
            if (!damagedBuilds.isEmpty()) {
                units = UnitsCenter.getFreeTerranSCVs();
                units = units.stream().filter(u -> !u.isRepairing()).toList();
                if (!units.isEmpty()) {
                    Unit target = damagedBuilds.get(0);
                    CommandQueue.repair(target.getID());
                    listeners.forEach(l -> l.ordersUpdated(buildOrders));
                    return;
                }
            }
        }

        /**
         * is there any queued gathering mineral action?
         */
        Optional<BuildOrder> optional = buildOrders.stream()
                .filter(ba -> ba.action == PlannedAction.gather_Mineral
                        && (ba.getStatus() == OrderStatus.Queued || ba.getStatus() == OrderStatus.Running))
                .findFirst();
        if (optional.isPresent()) {
            // if yes, check if is there enough minerals to complete the action.
            BuildOrder buildOrder = optional.get();
            buildOrder.setStatus(OrderStatus.Running);
            if (RBWListener.currentMinerals >= buildOrder.quantity) {
                buildOrder.setStatus(OrderStatus.Completed);
            } else {
                listeners.forEach(l -> l.ordersUpdated(buildOrders));
                return;
            }
        }

        /**
         * is there any queued gathering gas action?
         */
        optional = buildOrders.stream()
                .filter(ba -> ba.action == PlannedAction.gather_Gas
                        && (ba.getStatus() == OrderStatus.Queued || ba.getStatus() == OrderStatus.Running))
                .findFirst();
        if (optional.isPresent()) {
            // if yes, check if is there enough gas to complete the action.
            BuildOrder buildOrder = optional.get();
            buildOrder.setStatus(OrderStatus.Running);
            if (RBWListener.currentGas >= buildOrder.quantity) {
                buildOrder.setStatus(OrderStatus.Completed);
            } else {
                listeners.forEach(l -> l.ordersUpdated(buildOrders));
                return;
            }
        }

        /**
         * check if there is any build order that has been issued. if so return until it
         * start to run
         */
        optional = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.build)
                        && bo.getStatus() == OrderStatus.Issued)
                .findFirst();
        if (optional.isPresent()) {
            listeners.forEach(l -> l.ordersUpdated(buildOrders));
            return;
        }

        /**
         * check if the next unit to build requred the current building unit to be
         * completed
         */
        Optional<BuildOrder> optionalNext = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.build)
                        && bo.getStatus() == OrderStatus.Queued)
                .findFirst();

        Optional<BuildOrder> optionalCurrent = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.build)
                        && bo.getStatus() == OrderStatus.Running)
                .findFirst();

        if (optionalNext.isPresent() && optionalCurrent.isPresent()) {
            UnitType nextUnit = optionalNext.get().unitType;
            UnitType currentUnit = optionalCurrent.get().unitType;
            Map<UnitType, Integer> requiredUnits = nextUnit.requiredUnits();
            if (requiredUnits.containsKey(currentUnit)) {
                listeners.forEach(l -> l.ordersUpdated(buildOrders));
                return;
            }
        }

        /**
         * start the next queued build
         */
        optional = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.build)
                        && bo.getStatus() == OrderStatus.Queued)
                .findFirst();
        if (optional.isPresent()) {
            BuildOrder buildOrder = optional.get();
            Command command = CommandQueue.build(buildOrder.unitType);
            buildOrder.message = command.message;
            buildOrder.setStatus(command.status);

            // if command is queued, the build order is considered issued
            buildOrder.setStatus(command.status == OrderStatus.Queued ? OrderStatus.Issued : command.status);
            
            listeners.forEach(l -> l.ordersUpdated(buildOrders));
            return;
        }

        /**
         * check if the current running build order affect a training command
         */
        Optional<BuildOrder> currentBuilding = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.build)
                        && bo.getStatus() == OrderStatus.Running)
                .findFirst();

        Optional<BuildOrder> nextTraining = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.train)
                        && bo.getStatus() == OrderStatus.Queued)
                .findFirst();

        if (nextTraining.isPresent() && currentBuilding.isPresent()) {
            UnitType nextUnit = nextTraining.get().unitType;
            UnitType currentUnit = currentBuilding.get().unitType;
            Map<UnitType, Integer> requiredUnits = nextUnit.requiredUnits();
            if (requiredUnits.containsKey(currentUnit)) {
                listeners.forEach(l -> l.ordersUpdated(buildOrders));
                return;
            }
        }

        /**
         * start the next queued training
         */
        optional = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.train)
                        && bo.getStatus() == OrderStatus.Queued)
                .findFirst();
        if (optional.isPresent()) {
            BuildOrder buildOrder = optional.get();
            Command command = CommandQueue.train(buildOrder.unitType);
            // silent ignore if the training facility is full
            if (command.status == OrderStatus.Error && command.cause == Cause.Trainer_Full)
                return;

            buildOrder.message = command.message;
            buildOrder.setStatus(OrderStatus.Issued);
            listeners.forEach(l -> l.ordersUpdated(buildOrders));
            return;
        }

        /**
         * start the next queued research or upgrade action.
         */
        optional = buildOrders.stream()
                .filter(bo -> (bo.action == StarCraftConstants.PlannedAction.research
                        || bo.action == StarCraftConstants.PlannedAction.upgrade)
                        && bo.getStatus() == OrderStatus.Queued)
                .findFirst();
        if (optional.isPresent()) {
            BuildOrder buildOrder = optional.get();
            Command command = null;
            // Research
            if (buildOrder.action == StarCraftConstants.PlannedAction.research)
                command = CommandQueue.research(buildOrder.techType);

            // upgrade
            if (buildOrder.action == StarCraftConstants.PlannedAction.upgrade)
                command = CommandQueue.upgrade(buildOrder.upgradeType);

            buildOrder.message = command.message;
            buildOrder.setStatus(OrderStatus.Running);
        }

        /**
         * update upgrades
         */
        for (UpgradeType upgradeType : UpgradeType.values()) {
            int prev = upgradeLevels.getOrDefault(upgradeType, 0);
            int newLvl = RBWListener.game.self().getUpgradeLevel(upgradeType);
            if (newLvl > prev) {
                for (List<BuildOrder> buildOrders : orders.values()) {
                    for (BuildOrder buildOrder : buildOrders) {
                        if (buildOrder.upgradeType == upgradeType && buildOrder.getStatus() == OrderStatus.Running) {
                            buildOrder.setStatus(OrderStatus.Completed);
                            upgradeLevels.put(upgradeType, newLvl);
                        }
                    }
                }
            }
        }

        /**
         * update researchs
         */
        for (TechType techType : TechType.values()) {
            boolean prev = techTypes.getOrDefault(techType, false);
            boolean newLvl = RBWListener.game.self().hasResearched(techType);
            if (newLvl && !prev) {
                for (List<BuildOrder> buildOrders : orders.values()) {
                    for (BuildOrder buildOrder : buildOrders) {
                        if (buildOrder.techType == techType && buildOrder.getStatus() == OrderStatus.Running) {
                            buildOrder.setStatus(OrderStatus.Completed);
                            techTypes.put(techType, newLvl);
                        }
                    }
                }
            }
        }

        // notify all listeners about the updated build orders
        listeners.forEach(l -> l.ordersUpdated(buildOrders));
    }

    /**
     * create a plan for the specified unit type and quantity using the PDDL
     * planner. The plan or result of this method will be a list of actions to be
     * executed in order to achieve the desired state of the
     * game.
     * 
     * @param unitType - the type of unit
     * @param quantity - the number of units
     * @return the plan
     */
    public static String addBuildOrder(UnitType unitType, int quantity) {
        // fail save
        Optional<BuildOrder> optional = buildOrders.stream()
                .filter(bo -> bo.unitType == unitType && bo.quantity == quantity
                        && (bo.getStatus() == OrderStatus.Queued || bo.getStatus() == OrderStatus.Running))
                .findFirst();
        if (optional.isPresent()) {
            throw new StarCraftException("An order for " + quantity + " of " + unitType + " is already in.");
        }

        String voucher = "B-" + StarCraftConstants.getNextId();
        RPDDLProblem pddlProblem = new RPDDLProblem("Build goal for " + unitType + " x" + quantity);
        pddlProblem.setBuildGoal(unitType, quantity);

        executorService.submit(() -> solve(voucher, pddlProblem));

        List<BuildOrder> buildOrders2 = new ArrayList<>();
        orders.put(voucher, buildOrders2);
        return voucher;
    }

    public static String addBuildOrder(UpgradeType upgradeType, int quantity) {
        RPDDLProblem pddlProblem = new RPDDLProblem("Upgrade goal for " + upgradeType);
        pddlProblem.setUpgradeGoal(upgradeType, quantity);
        String voucher = "U-" + StarCraftConstants.getNextId();

        executorService.submit(() -> solve(voucher, pddlProblem));

        List<BuildOrder> buildOrders2 = new ArrayList<>();
        orders.put(voucher, buildOrders2);
        return voucher;
    }

    public static String addBuildOrder(TechType techType) {
        String voucher = "R-" + StarCraftConstants.getNextId();
        RPDDLProblem pddlProblem = new RPDDLProblem("Research goal for " + techType);
        pddlProblem.setResearchGoal(techType);

        executorService.submit(() -> solve(voucher, pddlProblem));

        List<BuildOrder> buildOrders2 = new ArrayList<>();
        orders.put(voucher, buildOrders2);
        return voucher;
    }

    public static List<BuildOrder> getBuildOrders(String voucher) {
        return orders.get(voucher);
    }

    private static List<BuildOrder> solve(String voucher, RPDDLProblem pddlProblem) {
        // configure the PDDL problem for the given unit type and quantity
        pddlProblem.printProblem = false;
        String problem = pddlProblem.getPDDLProblem();

        // parse and configure the planner
        String domain = RUtils.getResourceFile("./starcraft-domain.pddl");
        // String planner = "opt-blind";
        String planner = "sat-hmrp";
        String[] args1 = { "-o", domain, "-f", problem, "-planner", planner, "silent", "true" };
        RENHSP renhsp = new RENHSP(false);
        renhsp.parseInput(args1);
        renhsp.configurePlanner();
        if (!renhsp.parsingDomainAndProblem())
            throw new StarCraftException("Error parsing domain and problem files.");

        // solve the planning problem
        LinkedList<ImmutablePair<BigDecimal, TransitionGround>> plan = renhsp.planning();
        List<String> planStrings = plan.stream().map(inpair -> inpair.getRight().getName()).toList();

        if (planStrings == null || planStrings.isEmpty())
            throw new StarCraftException("No plan found for build order: " + pddlProblem.description);

        // convert the plan strings into build orders
        List<BuildOrder> planOrders = BuildOrder.getBuildOrders(planStrings);
        List<BuildOrder> folder = orders.get(voucher);
        folder.addAll(planOrders);
        buildOrders.addAll(planOrders);

        for (LogisticCenterListener listener : listeners) {
            listener.ordersUpdated(buildOrders);
        }
        return planOrders;
    }

    /**
     * Adds a listener to the logistic center that will be notified of updates to
     * the build orders.
     * 
     * @param listener - the listener
     */
    public static void addListener(LogisticCenterListener listener) {
        listeners.add(listener);
    }

    // public static void main(String[] args) {
    // RPDDLProblem pddlProblem = new RPDDLProblem("Test environment");
    // // pddlProblem.setResearchGoal(TechType.Tank_Siege_Mode);
    // pddlProblem.setUpgradeGoal(UpgradeType.U_238_Shells, 1);
    // pddlProblem.isTest = true;
    // pddlProblem.unitsTest.add(Pair.of(UnitType.Terran_Command_Center, 1));
    // pddlProblem.unitsTest.add(Pair.of(UnitType.Terran_SCV, 4));
    // String problem = pddlProblem.getPDDLProblem();

    // // parse and configure the planner
    // String domain = RUtils.getResourceFile("./starcraft-domain.pddl");
    // // String planner = "opt-blind";
    // String planner = "sat-hmrp";
    // String[] args1 = { "-o", domain, "-f", problem, "-planner", planner,
    // "silent", "true" };
    // RENHSP renhsp = new RENHSP(false);
    // renhsp.parseInput(args1);
    // renhsp.configurePlanner();
    // if (!renhsp.parsingDomainAndProblem())
    // throw new StarCraftException("Error parsing domain and problem files.");

    // // solve the planning problem
    // LinkedList<ImmutablePair<BigDecimal, TransitionGround>> plan =
    // renhsp.planning();
    // List<String> planStrings = plan.stream().map(inpair ->
    // inpair.getRight().getName()).toList();
    // planStrings.forEach(System.out::println);
    // }
}
