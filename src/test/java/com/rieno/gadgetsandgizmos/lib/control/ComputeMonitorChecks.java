package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.List;

// Verify installed-only resource gauges and the transient packet format without constructing fake controllers
public final class ComputeMonitorChecks{
    private static int checks;

    public static void main(String[] args){
        var empty = ComputeMonitorSnapshot.of(3, List.of(), new ComputeBudget.Resources(42, 72, 11), 200, 100);
        check(empty.active() && empty.modules() == 3 && empty.metrics().isEmpty(), "Empty clusters show no fabricated hardware gauges");
        var ramOnly = ComputeMonitorSnapshot.of(2, List.of(hardware(ComputeUpgradeItem.Kind.RAM, 1000)),
                new ComputeBudget.Resources(800, 890, 900), 30, 10);
        check(ramOnly.metrics().size() == 1 && ramOnly.metrics().getFirst().resource() == ComputeMonitorSnapshot.Resource.RAM,
                "RAM-only clusters do not gain CPU or storage displays");
        check(ramOnly.metrics().getFirst().percent() == 89, "RAM reports cluster usage as a capacity percentage");
        var hardware = List.of(hardware(ComputeUpgradeItem.Kind.CPU, 1000),
                new ComputeResources.Hardware(ComputeUpgradeItem.Kind.CPU, 2, 1000, 2),
                hardware(ComputeUpgradeItem.Kind.RAM, 1000), hardware(ComputeUpgradeItem.Kind.RAM, 3000),
                hardware(ComputeUpgradeItem.Kind.SSD, 1000), hardware(ComputeUpgradeItem.Kind.SSD, 2000),
                hardware(ComputeUpgradeItem.Kind.MINIDISK, 500));
        long cpuCapacity = ComputeBudget.cpuNanos(1000, 3);
        var demand = new ComputeBudget.Resources(cpuCapacity * 12 / 100, 3560, 200);
        var snapshot = ComputeMonitorSnapshot.of(5, hardware, demand, 1300, 250);
        check(snapshot.metrics().size() == 4, "Each installed resource type has exactly one combined gauge");
        var cpu = snapshot.metrics().get(0);
        var ram = snapshot.metrics().get(1);
        var ssd = snapshot.metrics().get(2);
        var disk = snapshot.metrics().get(3);
        check(cpu.resource() == ComputeMonitorSnapshot.Resource.CPU && cpu.capacity() == cpuCapacity && cpu.percent() == 12,
                "CPU capacity sums every installed core and tier, with measured pooled load");
        check(ram.capacity() == 4000 && ram.percent() == 89, "RAM sums capacities across modules before calculating usage");
        check(ssd.capacity() == 3000 && ssd.used() == 1500 && ssd.percent() == 50,
                "SSD usage combines reserved cluster demand and actual fixed-disk files");
        check(disk.capacity() == 500 && disk.used() == 250 && disk.percent() == 50,
                "Removable disks have their own usage and do not enlarge SSD capacity");
        check(ComputeMonitorSnapshot.fromTag(snapshot.toTag()).equals(snapshot), "Cluster samples survive client packet serialization");
        check(ComputeMonitorSnapshot.fromTag(empty.toTag()).equals(empty), "An enabled empty monitor survives client updates");
        check(ComputeMonitorSnapshot.fromTag(new CompoundTag()).equals(ComputeMonitorSnapshot.NONE),
                "Older module packets default to an inactive display");
        check(ComputeMonitorSnapshot.fromTag(ComputeMonitorSnapshot.NONE.toTag()).equals(ComputeMonitorSnapshot.NONE),
                "Disabling or covering a module clears its client monitor");
        boolean immutable = false;
        try{ snapshot.metrics().clear(); }catch(UnsupportedOperationException expected){ immutable = true; }
        check(immutable, "Rendering cannot mutate the server resource snapshot");
        var overloaded = new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.CPU, 150, 100);
        check(overloaded.percent() == 150 && overloaded.fill() == 1, "Overload percentages remain visible while progress bars stay bounded");
        var negative = new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.RAM, -1, 100);
        check(negative.used() == 0 && negative.percent() == 0 && negative.fill() == 0, "Negative counters cannot invert a progress bar");
        var malformed = new CompoundTag(); malformed.putBoolean("Active", true);
        var entries = new ListTag();
        var unknown = new CompoundTag(); unknown.putString("Resource", "OTHER"); unknown.putLong("Capacity", 100); entries.add(unknown);
        var zero = new CompoundTag(); zero.putString("Resource", "CPU"); zero.putLong("Capacity", 0); entries.add(zero);
        malformed.put("Metrics", entries);
        check(ComputeMonitorSnapshot.fromTag(malformed).metrics().isEmpty(), "Unknown and zero-capacity metrics do not create gauges");
        var diskOnly = ComputeMonitorSnapshot.of(1, List.of(hardware(ComputeUpgradeItem.Kind.MINIDISK, 500)), ComputeBudget.Resources.ZERO, 0, 250);
        check(diskOnly.metrics().size() == 1 && diskOnly.metrics().getFirst().resource() == ComputeMonitorSnapshot.Resource.DISK,
                "Disk-only modules do not display CPU, RAM or SSD");
        var usage = new ComputeBudget.Resources(90, 400, 150).overflow(new ComputeBudget.Resources(20, 100, 50));
        check(usage.equals(new ComputeBudget.Resources(70, 300, 100)), "Controller built-in resources are not charged to installed module hardware");
        check(ComputeMediaIndicators.color(ComputeMediaIndicators.status(96, 100)) == 0xFFFF3838,
                "Nearly full resource bars use the shared overload colour");
        displaySpans();
        layouts();
        progressGeometry();
        System.out.println("Compute monitor checks passed: " + checks + " assertions");
    }

    private static void displaySpans(){
        var positions = new java.util.HashSet<net.minecraft.core.BlockPos>();
        for(var right : net.minecraft.core.Direction.Plane.HORIZONTAL){
            positions.clear();
            var origin = new net.minecraft.core.BlockPos(5, 4, 7);
            for(int index = 0; index < 3; index++) positions.add(origin.relative(right, index));
            var expected = com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan.discover(origin, right, positions::contains, 32);
            check(expected.origin().equals(origin) && expected.width() == 3, "Horizontal cluster tops form one three-slab display for every facing");
            for(var pos : positions){
                var span = com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan.discover(pos, right, positions::contains, 32);
                check(span.equals(expected), "Every row member chooses the same display origin and width");
            }
            positions.add(origin.above()); positions.add(origin.below());
            check(com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan.discover(origin, right, positions::contains, 32).width() == 3,
                    "Vertical cluster members contribute resources without widening the top display");
            positions.remove(origin.relative(right));
            check(com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan.discover(origin, right, positions::contains, 32).width() == 1,
                    "Covering the middle module separates the exposed row immediately");
            check(com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan.discover(origin.relative(right, 2), right, positions::contains, 32).width() == 1,
                    "The other side of a blocked row becomes an independent display");
        }
        var bounded = com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan.discover(net.minecraft.core.BlockPos.ZERO,
                net.minecraft.core.Direction.EAST, pos -> true, 32);
        check(bounded.width() == 32, "Display discovery is bounded and cannot load an unbounded row");
        for(int index = 0; index < 65; index++){
            var seed = new net.minecraft.core.BlockPos(index, 0, 0);
            var span = com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceSpan.discover(seed, net.minecraft.core.Direction.EAST,
                    pos -> pos.getY() == 0 && pos.getZ() == 0 && pos.getX() >= 0 && pos.getX() < 65, 32);
            check(span.origin().getX() == index / 32 * 32 && span.width() == (index < 64 ? 32 : 1),
                    "Long horizontal clusters partition into consistent native-sized canvases without overlapping roots");
        }
        check(!com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceLayout.opaqueBackground("graph", "widgets"),
                "ACC widget frames do not add a full background plane");
        check(com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceLayout.opaqueBackground("external", "")
                && com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceLayout.opaqueBackground("graph", "graph"),
                "Opaque terminal and graph modes retain their own canvas behaviour");
    }

    private static void layouts(){
        for(int columns : new int[]{1, 2, 3, 32}) for(int count = 1; count <= 4; count++){
            var gauges = ComputeMonitorLayout.gauges(columns, count);
            check(gauges.size() == count, "Only installed resource metrics receive a bar");
            for(var gauge : gauges){
                var bar = gauge.bar();
                check(gauge.vertical() == (columns > 1), "Single slabs use horizontal bars and connected slabs use vertical bars");
                check((bar.width() > bar.height()) == (columns == 1), "Progress orientation agrees with the actual bar bounds");
                check(bar.x() >= 0 && bar.y() >= 0 && bar.x() + bar.width() <= ComputeMonitorLayout.width(columns)
                        && bar.y() + bar.height() <= ComputeMonitorLayout.HEIGHT,
                        "Resource bars fit inside the connected display border");
                check(gauge.labelWidth() > 0 && (columns == 1 || gauge.labelX() > bar.x() + bar.width()),
                        "Wide-display percentages sit beside their vertical bars");
            }
        }
        check(ComputeMonitorLayout.gauges(1, 0).isEmpty(), "Empty modules have no resource bars");
        check(ComputeMonitorLayout.usageColor(0) == 0xFF44E060 && ComputeMonitorLayout.usageColor(.5) == 0xFFFFD740
                && ComputeMonitorLayout.usageColor(1) == 0xFFFF3838, "Usage follows the green-to-yellow-to-red colour ramp");
        check(ComputeMonitorLayout.usageColor(.51) == ComputeMonitorLayout.usageColor(.54)
                && ComputeMonitorLayout.usageColor(.55) != ComputeMonitorLayout.usageColor(.54),
                "Usage colours advance in five-percent steps");
        check(ComputeMonitorLayout.usageColor(5) == ComputeMonitorLayout.usageColor(1)
                && ComputeMonitorLayout.usageColor(-1) == ComputeMonitorLayout.usageColor(0),
                "Overload and negative values keep bounded colours");
    }

    private static void progressGeometry(){
        record Quad(double[] points, int layer){}
        var quads = new java.util.ArrayList<Quad>();
        com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.Canvas canvas =
                (x1,y1,x2,y2,x3,y3,x4,y4,color,layer) -> quads.add(new Quad(new double[]{x1,y1,x2,y2,x3,y3,x4,y4}, layer));
        var palette = com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.Palette.DEFAULT;
        var bounds = new com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.Rect(10, 20, 8, 40);
        com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.progress(canvas, bounds, palette,
                com.rieno.gadgetsandgizmos.lib.display.HudStyleCatalog.ProgressStyle.SOLID, .25, true);
        double minFillY = Double.POSITIVE_INFINITY, maxFillY = Double.NEGATIVE_INFINITY;
        for(var quad : quads){
            for(int index = 0; index < 8; index += 2){
                check(quad.points()[index] >= 10 && quad.points()[index] <= 18 && quad.points()[index + 1] >= 20 && quad.points()[index + 1] <= 60,
                        "Rotated native progress geometry stays inside its vertical bounds");
                if(quad.layer() == 11){ minFillY = Math.min(minFillY, quad.points()[index + 1]); maxFillY = Math.max(maxFillY, quad.points()[index + 1]); }
            }
        }
        check(minFillY == 50 && maxFillY == 60, "A quarter-full native vertical bar fills the bottom quarter");
        check(quads.stream().anyMatch(quad -> quad.layer() == 0) && quads.stream().anyMatch(quad -> quad.layer() == 11),
                "Track and fill use distinct native painter layers instead of coplanar rectangles");
        quads.clear();
        var horizontal = new com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.Rect(0, 0, 80, 8);
        com.rieno.gadgetsandgizmos.lib.client.ui.HudControlRenderer.progress(canvas, horizontal, palette,
                com.rieno.gadgetsandgizmos.lib.display.HudStyleCatalog.ProgressStyle.SOLID, .5, false);
        double maxFillX = quads.stream().filter(quad -> quad.layer() == 11).flatMapToDouble(quad ->
                java.util.stream.IntStream.range(0, 4).mapToDouble(index -> quad.points()[index * 2])).max().orElse(-1);
        check(maxFillX == 40, "Horizontal progress uses the original ACC widget geometry and fill fraction");
    }

    private static ComputeResources.Hardware hardware(ComputeUpgradeItem.Kind kind, long capacity){
        return new ComputeResources.Hardware(kind, 1, capacity);
    }
    private static void check(boolean valid, String message){
        if(!valid) throw new AssertionError(message);
        checks++;
    }
}
