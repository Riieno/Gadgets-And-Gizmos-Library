package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.graph.ComputeClusterGraphNodes;
import com.rieno.gadgetsandgizmos.lib.graph.GraphExecutionContext;
import com.rieno.gadgetsandgizmos.lib.graph.GraphServiceKey;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.graph.TargetGraphNodes;
import com.rieno.gadgetsandgizmos.lib.script.ScriptDirectoryStorage;
import net.minecraft.nbt.CompoundTag;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class ComputeClusterChecks{
    private static int checks;
    public static void main(String[] args) throws Exception{
        pool(); reports(); asynchronousMedia(); liveWorkload(); upgradeAdvice(); warnings();
        System.out.println("Compute cluster checks passed: " + checks + " assertions");
    }

    private static void pool(){
        Object world = new Object(), other = new Object(), first = new Object(), second = new Object();
        var left = new ComputeBudget.Resources(100, 1000, 500);
        var right = new ComputeBudget.Resources(300, 3000, 1500);
        ComputeResourcePool.publish(world, 100, first, Map.of("left", left, "right", right),
                new ComputeBudget.Resources(500, 4500, 2500), new ComputeBudget.Resources(100, 500, 500));
        var leftUse = ComputeResourcePool.usage(world, 100, null, Set.of(new String("left")));
        var rightUse = ComputeResourcePool.usage(world, 100, null, Set.of("right"));
        check(leftUse.used().equals(left), "Each cluster receives its capacity-weighted share of module demand");
        check(rightUse.used().equals(right), "Shared ACCs distribute their workload across all connected clusters");
        check(leftUse.executedCpuNanos()==0,"Reserved cluster demand is not executed CPU work");
        ComputeExecution.record(world,100,first,300);
        check(ComputeResourcePool.usage(world,100,null,Set.of("left")).executedCpuNanos()==50,
                "Executed CPU overflow is shared by capacity after built-in CPU work");
        check(ComputeResourcePool.usage(world,102,null,Set.of("left")).executedCpuNanos()==0
                &&ComputeResourcePool.usage(world,102,null,Set.of("left")).used().cpuNanos()==100,
                "Blocked work expires while its hardware reservation remains enforceable");
        var combined = ComputeResourcePool.usage(world, 100, null, Set.of("left", "right"));
        check(combined.used().equals(left.plus(right)) && combined.consumers() == 1, "Combined totals count each ACC once");
        check(ComputeResourcePool.usage(world, 100, first, Set.of("left", "right")).consumers() == 0,
                "Budget enforcement excludes the querying ACC's own usage");
        check(ComputeResourcePool.usage(other, 100, null, Set.of("left")).consumers() == 0
                && ComputeResourcePool.usage(world, 100, null, Set.of("left")).consumers() == 1,
                "Querying another server never discards the active world's shared pool");
        ComputeResourcePool.publish(world, 100, second, Map.of("left", left), new ComputeBudget.Resources(50, 200, 25), ComputeBudget.Resources.ZERO);
        check(ComputeResourcePool.usage(world, 100, null, Set.of("left")).used().equals(new ComputeBudget.Resources(150, 1200, 525)),
                "A second connected ACC immediately contributes to shared usage");
        ComputeResourcePool.remove(first);
        check(ComputeResourcePool.usage(world, 100, null, Set.of("left")).used().equals(new ComputeBudget.Resources(50, 200, 25)),
                "Breaking or unloading an ACC releases its pool demand immediately");
        check(ComputeResourcePool.usage(world, 141, null, Set.of("left")).consumers() == 0,
                "Unpublished consumers expire instead of holding resource usage forever");
        ComputeResourcePool.remove(second);
    }

    private static void reports(){
        var hardware = List.of(new ComputeResources.Hardware(ComputeUpgradeItem.Kind.CPU, 1, 1000, 2),
                new ComputeResources.Hardware(ComputeUpgradeItem.Kind.RAM, 1, 1000),
                new ComputeResources.Hardware(ComputeUpgradeItem.Kind.RAM, 2, 3000),
                new ComputeResources.Hardware(ComputeUpgradeItem.Kind.SSD, 1, 2000));
        var report = ComputeClusterStats.report(3, hardware, Map.of("test:cpu", Map.of("count", 1)),
                new ComputeResourcePool.Usage(new ComputeBudget.Resources(200, 1000, 100), new ComputeBudget.Resources(400, 2000, 200), 2),
                new ComputeMediaUsage.Totals(300, 0, true));
        var resources = ComputeClusterStats.map(report.get("resources"));
        check(ComputeClusterStats.number(ComputeClusterStats.map(resources.get("cpu")).get("cores")) == 2,
                "Programmatic CPU statistics retain core counts");
        var ram = ComputeClusterStats.map(resources.get("ram"));
        check(ComputeClusterStats.number(ram.get("capacity")) == 4000 && ComputeClusterStats.number(ram.get("used")) == 1000
                && ram.get("percent").equals(25D), "Resource maps expose combined capacity, live usage and precise percentages");
        check(ComputeClusterStats.number(ComputeClusterStats.map(resources.get("ssd")).get("used")) == 400,
                "SSD metrics include pooled reservations and sampled media files without duplication");
        var monitor = ComputeClusterStats.monitor(report);
        check(monitor.modules() == 3 && monitor.metrics().size() == 3 && monitor.metrics().get(1).used() == 1000,
                "Displays read the same shared statistics as programmatic graph nodes");
        Map<String, Object> statistics = Map.of("clusters", Map.of("cluster-a", report), "total", report, "attached", report);
        var selected = new CompoundTag(); selected.putString("NodeId", "cluster-a");
        check(ComputeClusterStats.selected(statistics, TargetGraphNodes.reference(selected)).equals(report),
                "Display nodes can select a specific connected cluster");
        check(ComputeClusterStats.selected(statistics, null).equals(report), "Unwired cluster inputs default to Attached");
        selected.putString("NodeId", "missing");
        check(ComputeClusterStats.selected(statistics, TargetGraphNodes.reference(selected)).isEmpty(),
                "Disconnected cluster selections never fall back to unrelated hardware");
        GraphExecutionContext context = new GraphExecutionContext(){
            @Override public long tick(){ return 0; }
            @Override public GraphValue state(String key){ return GraphValue.number(0); }
            @Override public void state(String key, GraphValue value){}
            @Override public <T> Optional<T> service(GraphServiceKey<T> key){
                return key.equals(ComputeClusterStats.SERVICE)
                        ? Optional.of(key.type().cast((ComputeClusterStats.Source)() -> statistics)) : Optional.empty();
            }
        };
        var outputs = ComputeClusterGraphNodes.execute(context, Map.of());
        check(outputs.keySet().equals(Set.of("clusters", "total")) && outputs.values().stream().allMatch(value -> value.type().equals("map")),
                "The companion node returns independent cluster and total maps through the shared graph service");
        check(ComputeClusterStats.node("acc_display_compute_module_stats") && ComputeClusterStats.node("compute_cluster_stats"),
                "Both new node types use the same compute-module availability gate");
        check(!ComputeClusterStats.available(List.of(), List.of()), "Compute nodes stay hidden without any module or configured cluster");
        var configured = new com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryNode("external-cluster",
                com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryKind.UPGRADE_MODULE, "compute", "test:module", "External", null, null);
        check(ComputeClusterStats.available(List.of(), List.of(configured)),
                "An explicitly added external cluster keeps the nodes available across chunk unloads");
    }

    private static void asynchronousMedia() throws Exception{
        var directory = Files.createTempDirectory("codex-compute-media-check-");
        Files.write(directory.resolve("data"), new byte[37]);
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var finished = new CountDownLatch(1);
        var worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        var entry = new ComputeMediaUsage.Entry();
        var opens = new java.util.concurrent.atomic.AtomicInteger();
        var storage = new ScriptDirectoryStorage(new ScriptDirectoryStorage.DirectoryRoot(){
            @Override public Optional<java.nio.file.Path> existing() throws java.io.IOException{
                entered.countDown();
                try{ if(!release.await(5, TimeUnit.SECONDS)) throw new java.io.IOException("fixture timeout"); }
                catch(InterruptedException failure){ throw new java.io.IOException(failure); }
                return Optional.of(directory);
            }
            @Override public java.nio.file.Path create(){ return directory; }
        }, 1000);
        java.util.concurrent.Executor executor = task -> worker.execute(() -> { try{ task.run(); }finally{ finished.countDown(); } });
        try{
            var initial = ComputeMediaUsage.poll(entry, 0, () -> { opens.incrementAndGet(); return storage; }, executor);
            check(!initial.ready() && entered.await(2, TimeUnit.SECONDS), "Initial file sampling runs on a worker");
            var next = java.util.concurrent.CompletableFuture.supplyAsync(() -> ComputeMediaUsage.poll(entry, 1,
                    () -> { throw new AssertionError("Repeated polls must not reopen or wait on locked storage"); }, executor)).get(2, TimeUnit.SECONDS);
            check(!next.ready() && opens.get() == 1, "Server quota and monitor reads return immediately while a disk scan holds its lock");
            release.countDown();
            check(finished.await(2, TimeUnit.SECONDS), "The sample completes after storage becomes available");
            var sampled = ComputeMediaUsage.poll(entry, 2, () -> storage, executor);
            check(sampled.ready() && sampled.used() == 37, "Live file byte counts are published after sampling");
            Files.write(directory.resolve("data"), new byte[91]);
            var changed = ComputeMediaUsage.poll(entry, 100, () -> { throw new AssertionError("Known media must reuse raw storage"); }, Runnable::run);
            check(changed.ready() && changed.used() == 91, "Subsequent samples reflect external file changes without reopening media");
        }finally{
            release.countDown(); worker.shutdownNow(); worker.awaitTermination(2, TimeUnit.SECONDS);
            Files.deleteIfExists(directory.resolve("data")); Files.deleteIfExists(directory);
        }
    }

    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }

    private static void liveWorkload(){
        var workload = new ComputeWorkload();
        var applied = new ComputeWorkload.Sample(10, 9, 10, 100);
        Object first = new Object(), second = new Object();
        workload.publish(first, 100, new ComputeWorkload.Sample(60, 70, 60, 200));
        workload.publish(second, 100, new ComputeWorkload.Sample(40, 50, 40, 150));
        var live = workload.combined(100, applied);
        check(live.equals(new ComputeWorkload.Sample(60, 70, 60, 200)), "Unsaved edits immediately contribute live resource demand without counting duplicate editors twice");
        workload.remove(first);
        check(workload.combined(100, applied).nodes() == 40, "Closing an editor immediately releases its preview reservation");
        check(workload.combined(141, applied).equals(applied), "Stale editor sessions cannot hold cluster resources indefinitely");
    }

    private static void upgradeAdvice(){
        var options = List.of(new ComputeBudgetAdvice.Option("test:ram1", ComputeUpgradeItem.Kind.RAM, 1, ComputeBudget.MIB, 1),
                new ComputeBudgetAdvice.Option("test:ram2", ComputeUpgradeItem.Kind.RAM, 2, 2 * ComputeBudget.MIB, 1),
                new ComputeBudgetAdvice.Option("test:cpu", ComputeUpgradeItem.Kind.CPU, 1, 1000, 2));
        var report = new ComputeBudget.Report(new ComputeBudget.Requirements(true, true, false), 100, 100,
                9 * ComputeBudget.MIB, 0, 0, 0);
        var advice = ComputeBudgetAdvice.shortages(report, 2, 0, options);
        check(advice.size() == 2 && advice.getFirst().alternatives().getFirst().count() == 1,
                "Exact CPU saturation still recommends an upgrade to bring usage strictly below 100 percent");
        var ram = advice.get(1);
        check(ram.excess() == ComputeBudget.MIB && ram.alternatives().getFirst().count() == 2
                && ram.alternatives().get(1).count() == 1,
                "Upgrade counts account for the excess and avoid leaving the graph exactly at 100 percent");
        check(options.getLast().contribution() == ComputeBudget.cpuNanos(1000, 2), "CPU recommendations include every core's capacity");
        check(ComputeBudgetAdvice.exhausted(report, 1, 0), "The toolbar warning appears at exact CPU saturation");
        check(!ComputeBudgetAdvice.exhausted(ComputeBudget.Report.NONE, 500, 500), "Disabled requirements do not show hardware warnings");
    }

    private static void warnings(){
        var warnings = new ComputeLimitWarnings();
        long ram = ComputeBudget.ramBytes(2, 0, 0), ssd = ComputeBudget.storageBytes(2);
        var report = new ComputeBudget.Report(new ComputeBudget.Requirements(true, true, true), 100, 101, ram, 0, ssd, 0);
        warnings.ramRejected(1, 0);
        warnings.update(report, 2, 0);
        check(warnings.messages().equals(List.of(ComputeLimitWarnings.RAM, ComputeLimitWarnings.SSD, ComputeLimitWarnings.CPU)),
                "Concurrent resource warnings form a persistent stack in creation order with the requested messages");
        warnings.update(report, 2, 0);
        check(warnings.messages().size() == 3, "Repeated updates do not duplicate persistent toasts");
        var improved = new ComputeBudget.Report(report.required(), 200, 101, ram + ComputeBudget.NODE_RAM_BYTES, 0, ssd + 1, 0);
        warnings.update(improved, 2, 0);
        check(warnings.messages().isEmpty(), "Installing sufficient upgrades clears only the resolved warnings");
        var exactCpu = new ComputeBudget.Report(new ComputeBudget.Requirements(true, false, false), 100, 100, 0, 0, 0, 0);
        warnings.update(exactCpu, 0, 0);
        check(warnings.messages().isEmpty(), "The CPU execution warning starts above, not at, 100 percent");
    }
}
