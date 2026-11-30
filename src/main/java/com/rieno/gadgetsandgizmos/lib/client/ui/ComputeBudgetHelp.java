package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.control.ComputeBudget;
import com.rieno.gadgetsandgizmos.lib.control.ComputeBudgetAdvice;
import com.rieno.gadgetsandgizmos.lib.control.ComputeUpgradeItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Locale;

// Describe enabled upgrade alternatives using the owning mod's registered hardware and item names
public final class ComputeBudgetHelp{
    private ComputeBudgetHelp(){}
    public static String text(ComputeBudget.Report report, int nodes, int wires, String namespace){
        var options = new ArrayList<ComputeBudgetAdvice.Option>();
        for(var item : BuiltInRegistries.ITEM){
            if(!(item instanceof ComputeUpgradeItem upgrade) || !upgrade.enabled()) continue;
            var id = BuiltInRegistries.ITEM.getKey(item);
            if(id.getNamespace().equals(namespace)) options.add(new ComputeBudgetAdvice.Option(id.toString(), upgrade.kind(),
                    upgrade.tier(), upgrade.capacity(), upgrade.cores()));
        }
        var shortages = ComputeBudgetAdvice.shortages(report, nodes, wires, options);
        if(shortages.isEmpty()) return "All graph resources are below 100%.";
        var text = new StringBuilder("Add upgrades to a connected Compute Module.\nChoose one alternative for each resource below.\n\n");
        for(var shortage : shortages){
            String percent = Double.isFinite(shortage.percent()) ? String.format(Locale.ROOT, "%.2f%%", shortage.percent()) : "no capacity";
            text.append(shortage.kind()).append(": ").append(percent).append(" used\n");
            text.append("Usage: ").append(amount(shortage.used(), shortage.kind())).append(" / ")
                    .append(amount(shortage.capacity(), shortage.kind())).append('\n');
            text.append("Over 100%: ").append(amount(shortage.excess(), shortage.kind()));
            if(Double.isFinite(shortage.percent())) text.append(String.format(Locale.ROOT, " (%.2f%%)", Math.max(0, shortage.percent() - 100)));
            text.append("\nTo get below 100%, add:\n");
            for(var alternative : shortage.alternatives()){
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(alternative.upgrade().id()));
                text.append("  ").append(alternative.count()).append(" x ").append(new ItemStack(item).getHoverName().getString()).append('\n');
            }
            if(shortage.alternatives().isEmpty()) text.append("  No enabled upgrades are available.\n");
            text.append('\n');
        }
        return text.toString();
    }
    private static String amount(long value, ComputeUpgradeItem.Kind kind){
        return switch(kind){
            case CPU -> String.format(Locale.ROOT, "%.2f us/tick", value / 1000D);
            case RAM -> String.format(Locale.ROOT, "%.2f MiB", value / (double)ComputeBudget.MIB);
            default -> String.format(Locale.ROOT, "%.2f KiB", value / (double)ComputeBudget.KIB);
        };
    }
}
