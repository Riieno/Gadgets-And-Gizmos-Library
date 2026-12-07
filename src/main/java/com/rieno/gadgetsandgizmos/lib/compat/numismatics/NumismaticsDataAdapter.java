package com.rieno.gadgetsandgizmos.lib.compat.numismatics;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataAdapter;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataPort;
import com.rieno.gadgetsandgizmos.lib.util.ReflectionMethods;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// Adapt the optional shop API without linking external implementation classes into the library
public final class NumismaticsDataAdapter implements BlockEntityDataAdapter<BlockEntity>{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final String PACKAGE = "dev.ithundxr.createnumismatics.";
    private static final ClassValue<Map<String, Field>> FIELDS = new ClassValue<>(){
        @Override protected Map<String, Field> computeValue(Class<?> type){
            Map<String, Field> fields = new LinkedHashMap<>();
            for(Class<?> current = type; current != null; current = current.getSuperclass()){
                for(Field field : current.getDeclaredFields())
                    if(field.trySetAccessible()) fields.putIfAbsent(field.getName(), field);
            }
            return Map.copyOf(fields);
        }
    };

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    @Override public Class<BlockEntity> targetType(){ return BlockEntity.class; }
    @Override public boolean supports(BlockEntity target){
        return target != null && target.getClass().getName().startsWith(PACKAGE);
    }

    // Bankers retain their separate account permissions; only customer shop blocks qualify
    public static boolean isShop(BlockEntity target){
        if(target == null || !target.getClass().getName().startsWith(PACKAGE)) return false;
        for(Class<?> type = target.getClass(); type != null; type = type.getSuperclass()){
            if(List.of("VendorBlockEntity", "SalepointBlockEntity", "AbstractDepositorBlockEntity")
                    .contains(type.getSimpleName())) return true;
        }
        return false;
    }

    @Override public long schemaRevision(BlockEntity target){
        Object state = call(target, "getSalepointState");
        return state == null ? 0 : state.getClass().getName().hashCode();
    }

    @Override public List<BlockEntityDataPort> ports(BlockEntity target){
        List<BlockEntityDataPort> ports = new ArrayList<>();
        if(method(target, "getTotalPrice", 0) != null){
            ports.add(BlockEntityDataPort.readWrite("price", "number"));
            for(Object coin : coins(target)){
                String id = ((Enum<?>)coin).name().toLowerCase(Locale.ROOT);
                ports.add(BlockEntityDataPort.readWrite("price_" + id, "number"));
                ports.add(BlockEntityDataPort.readable("cash_" + id, "number"));
            }
        }else if(method(target, "getCoin", 0) != null){
            ports.add(BlockEntityDataPort.readable("price", "number"));
            ports.add(BlockEntityDataPort.readWrite("coin", "string"));
        }
        ports.add(BlockEntityDataPort.readable("cash", "number"));
        ports.add(BlockEntityDataPort.readable("account", "string"));
        ports.add(BlockEntityDataPort.readable("balance", "number"));
        if(method(target, "getMode", 0) != null){
            var options = List.of("SELL", "BUY");
            Object mode = call(target, "getMode");
            if(mode instanceof Enum<?> value) options = java.util.Arrays.stream(value.getDeclaringClass().getEnumConstants())
                    .map(val -> ((Enum<?>)val).name()).toList();
            ports.add(new BlockEntityDataPort("mode", "string", BlockEntityDataPort.Access.READ_WRITE, options));
            ports.add(BlockEntityDataPort.readable("creative", "boolean"));
            ports.add(BlockEntityDataPort.readable("stock", "number"));
            ports.add(BlockEntityDataPort.readable("stock_items", "list"));
            ports.add(BlockEntityDataPort.readWrite("sale_amount", "number"));
            ports.add(BlockEntityDataPort.readWrite("sale_product", "string"));
            ports.add(BlockEntityDataPort.readWrite("automated_extraction", "boolean"));
        }
        if(method(target, "getSalepointState", 0) != null){
            ports.add(BlockEntityDataPort.readable("sale_type", "string"));
            ports.add(BlockEntityDataPort.readWrite("sale_amount", "number"));
            ports.add(BlockEntityDataPort.readable("sale_capacity", "number"));
            ports.add(BlockEntityDataPort.readWrite("sale_product", "string"));
            ports.add(BlockEntityDataPort.readWrite("sale_fluid", "string"));
            ports.add(BlockEntityDataPort.readable("stock", "number"));
            ports.add(BlockEntityDataPort.readable("stock_units", "number"));
            ports.add(BlockEntityDataPort.readable("transaction_active", "boolean"));
            ports.add(BlockEntityDataPort.readable("transaction_count", "number"));
            ports.add(BlockEntityDataPort.readable("transaction_progress", "number"));
            ports.add(BlockEntityDataPort.readable("transaction_price", "number"));
        }
        return List.copyOf(ports);
    }

    @Override public GraphValue read(BlockEntity target, String port){
        Object state = call(target, "getSalepointState");
        Object filter = state == null ? call(target, "getFilterItem") : call(state, "getFilter");
        Object transaction = call(target, "getTransaction");
        if(port.startsWith("price_")) return GraphValue.number(number(call(target, "getPrice", coin(target, port.substring(6)))));
        if(port.startsWith("cash_")){
            Object coin = coin(target, port.substring(5));
            Object count = call(target, "getCoinCount", coin);
            return GraphValue.number(number(count == null ? call(target, "getCoinAmount", coin) : count));
        }
        return switch(port){
            case "price" -> GraphValue.number(method(target, "getTotalPrice", 0) != null
                    ? number(call(target, "getTotalPrice")) : number(field(call(target, "getCoin"), "value")));
            case "coin" -> GraphValue.string(String.valueOf(call(target, "getCoin")));
            case "cash" -> GraphValue.number(number(call(field(target, "inventory"), "getValue")));
            case "account" -> GraphValue.string(accountId(target));
            case "balance" -> GraphValue.number(number(call(account(target), "getBalance")));
            case "mode" -> GraphValue.string(String.valueOf(call(target, "getMode")));
            case "creative" -> GraphValue.bool(Boolean.TRUE.equals(call(target, "isCreativeVendor")));
            case "automated_extraction" -> GraphValue.bool(Boolean.TRUE.equals(call(target, "isAutomatedExtractionEnabled")));
            case "sale_type" -> GraphValue.string(state == null ? "" : String.valueOf(call(call(state, "getType"), "getId")).toLowerCase(Locale.ROOT));
            case "sale_amount" -> GraphValue.number(amount(filter));
            case "sale_capacity" -> GraphValue.number(number(call(state, "getFilterCapacity")));
            case "sale_product" -> GraphValue.string(filter instanceof ItemStack stack && !stack.isEmpty()
                    ? BuiltInRegistries.ITEM.getKey(stack.getItem()).toString() : "");
            case "sale_fluid" -> GraphValue.string(call(filter, "getFluid") instanceof net.minecraft.world.level.material.Fluid fluid
                    ? BuiltInRegistries.FLUID.getKey(fluid).toString() : "");
            case "stock" -> GraphValue.number(state == null ? stock(target, filter) : buffered(state, target));
            case "stock_units" -> GraphValue.number(amount(filter) > 0 ? buffered(state, target) / amount(filter) : 0);
            case "stock_items" -> GraphValue.list(items(target));
            case "transaction_active" -> GraphValue.bool(transaction != null);
            case "transaction_count" -> GraphValue.number(number(call(transaction, "multiplier")));
            case "transaction_progress" -> GraphValue.number(number(call(transaction, "progress")));
            case "transaction_price" -> GraphValue.number(number(call(transaction, "totalPrice")));
            default -> null;
        };
    }

    @Override public boolean writeAll(BlockEntity target, Map<String, GraphValue> values){
        Map<String, GraphValue> ordered = new LinkedHashMap<>();
        for(String selector : List.of("price", "mode", "coin", "sale_product", "sale_fluid"))
            if(values.containsKey(selector)) ordered.put(selector, values.get(selector));
        ordered.putAll(values);
        boolean changed = false;
        for(var entry : ordered.entrySet()) changed |= write(target, entry.getKey(), entry.getValue());
        return changed;
    }

    @Override public boolean write(BlockEntity target, String port, GraphValue value){
        if(target.getLevel() == null || target.getLevel().isClientSide) return false;
        boolean changed = false;
        if("price".equals(port) || port.startsWith("price_")){
            double amount = value.asNumber();
            if(!Double.isFinite(amount) || amount < 0 || amount > Integer.MAX_VALUE || amount != Math.floor(amount)) return false;
            if(call(target, "getTransaction") != null) return false;
            if("price".equals(port)){
                List<Object> coins = new ArrayList<>(coins(target));
                coins.sort(java.util.Comparator.comparingLong(coin -> -number(field(coin, "value"))));
                long remaining = (long)amount;
                if(coins.isEmpty()) return false;
                for(Object coin : coins){
                    long denomination = number(field(coin, "value"));
                    if(denomination <= 0) return false;
                    int count = (int)(remaining / denomination);
                    if(!invoke(target, "setPrice", coin, count)) return false;
                    remaining %= denomination;
                }
                changed = remaining == 0;
            }else{
                Object coin = coin(target, port.substring(6));
                long total = number(call(target, "getTotalPrice"));
                long denomination = number(field(coin, "value"));
                long previous = number(call(target, "getPrice", coin));
                long next = total - previous * denomination + (long)amount * denomination;
                changed = coin != null && next >= 0 && next <= Integer.MAX_VALUE
                        && invoke(target, "setPrice", coin, (int)amount);
            }
        }else if("mode".equals(port) || "coin".equals(port)){
            Object current = call(target, "mode".equals(port) ? "getMode" : "getCoin");
            if(current instanceof Enum<?> enumValue){
                for(Object option : enumValue.getDeclaringClass().getEnumConstants()){
                    if(((Enum<?>)option).name().equalsIgnoreCase(value.asString()))
                        changed = invoke(target, "mode".equals(port) ? "setMode" : "setCoin", option);
                }
            }
        }else if("automated_extraction".equals(port)){
            changed = invoke(target, "setAutomatedExtractionEnabled", value.asBoolean());
        }else if("sale_amount".equals(port) || "sale_fluid".equals(port) || "sale_product".equals(port)){
            if(call(target, "getTransaction") != null) return false;
            Object state = call(target, "getSalepointState");
            Object filter = state == null ? call(target, "getFilterItem") : call(state, "getFilter");
            long amount = "sale_amount".equals(port) ? (long)value.asNumber() : Math.max(1, amount(filter));
            if("sale_amount".equals(port) && (!Double.isFinite(value.asNumber()) || value.asNumber() != amount)) return false;
            if(amount < 1 || amount > Integer.MAX_VALUE) return false;
            if(filter instanceof ItemStack stack){
                if("sale_fluid".equals(port)) return false;
                ItemStack selected = stack.copy();
                if("sale_product".equals(port)){
                    ResourceLocation id = ResourceLocation.tryParse(value.asString());
                    if(id == null || !BuiltInRegistries.ITEM.containsKey(id)) return false;
                    selected = new ItemStack(BuiltInRegistries.ITEM.get(id));
                    amount = Math.min(amount, selected.getMaxStackSize());
                }
                if(amount > selected.getMaxStackSize() || selected.isEmpty()) return false;
                selected.setCount((int)amount);
                if(state == null && field(target, "filterContainer") instanceof Container container){
                    container.setItem(0, selected);
                    changed = true;
                }else changed = Boolean.TRUE.equals(call(state, "setFilter", selected, target.getLevel(), target.getBlockPos(), null));
            }else if(filter != null){
                if("sale_product".equals(port)) return false;
                Object selected = call(filter, "copy");
                if("sale_fluid".equals(port)){
                    ResourceLocation id = ResourceLocation.tryParse(value.asString());
                    if(id == null || !BuiltInRegistries.FLUID.containsKey(id)) return false;
                    Method create = ReflectionMethods.find(filter.getClass(), "create", net.minecraft.world.level.material.Fluid.class, long.class);
                    if(create == null){
                        for(Class<?> type = filter.getClass().getSuperclass(); type != null && create == null; type = type.getSuperclass())
                            create = ReflectionMethods.find(type, "create", net.minecraft.world.level.material.Fluid.class, long.class);
                    }
                    selected = execute(create, null, BuiltInRegistries.FLUID.get(id), amount);
                }else if(!invoke(selected, "setAmount", amount)) return false;
                if(selected != null) changed = Boolean.TRUE.equals(call(state, "setFilter", selected, target.getLevel(), target.getBlockPos(), null));
            }
        }
        if(changed){
            target.setChanged();
            invoke(target, "notifyUpdate");
        }
        return changed;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static long stock(BlockEntity target, Object filter){
        if(!(target instanceof Container container)) return 0;
        long total = 0;
        for(int idx = 0; idx < container.getContainerSize(); idx++){
            ItemStack stack = container.getItem(idx);
            if(!(filter instanceof ItemStack selected) || ItemStack.isSameItemSameComponents(stack, selected)) total += stack.getCount();
        }
        return total;
    }

    private static List<Map<String, Object>> items(BlockEntity target){
        List<Map<String, Object>> items = new ArrayList<>();
        if(target instanceof Container container) for(int idx = 0; idx < container.getContainerSize(); idx++){
            ItemStack stack = container.getItem(idx);
            if(!stack.isEmpty()) items.add(Map.of("slot", idx, "item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), "amount", stack.getCount()));
        }
        return List.copyOf(items);
    }

    static long buffered(Object state, BlockEntity target){
        if(state == null) return 0;
        Object raw = field(state, "buffer");
        if(raw == null) raw = field(state, "tank");
        if(raw == null) raw = field(call(state, "getBuffer"), "buffer");
        if(raw == null) raw = field(call(state, "getBuffer"), "tank");
        if(raw instanceof Container container){
            long count = 0;
            for(int idx = 0; idx < container.getContainerSize(); idx++) count += container.getItem(idx).getCount();
            return count;
        }
        Object stored = call(raw, "getAmount");
        if(stored == null) stored = call(raw, "getFluidAmount");
        return number(stored);
    }

    static long amount(Object value){ return value instanceof ItemStack stack ? stack.getCount() : number(call(value, "getAmount")); }
    static long number(Object value){ return value instanceof Number number ? number.longValue() : 0; }
    private static String accountId(BlockEntity target){
        Object id = call(target, "getDepositAccount");
        if(id == null) id = field(call(target, "getAccount"), "id");
        return id instanceof UUID ? id.toString() : "";
    }
    private static Object account(BlockEntity target){
        Object account = call(target, "getAccount");
        if(account != null) return account;
        Object id = call(target, "getDepositAccount");
        if(!(id instanceof UUID)) return null;
        try{
            Class<?> mod = Class.forName(PACKAGE + "Numismatics", false, target.getClass().getClassLoader());
            return call(mod.getField("BANK").get(null), "getAccount", id);
        }catch(ReflectiveOperationException | LinkageError err){ return null; }
    }
    private static List<Object> coins(Object target){
        Method method = method(target, "getPrice", 1);
        Object[] constants = method == null ? null : method.getParameterTypes()[0].getEnumConstants();
        return constants == null ? List.of() : List.of(constants);
    }
    private static Object coin(Object target, String id){
        return coins(target).stream().filter(coin -> ((Enum<?>)coin).name().equalsIgnoreCase(id)).findFirst().orElse(null);
    }
    static Object field(Object target, String name){
        if(target == null) return null;
        Field field = FIELDS.get(target.getClass()).get(name);
        try{ return field == null ? null : field.get(target); }
        catch(IllegalAccessException err){ return null; }
    }
    private static Method method(Object target, String name, int count){
        return target == null ? null : ReflectionMethods.find(target.getClass(), name, count);
    }
    static Object call(Object target, String name, Object... args){ return execute(method(target, name, args.length), target, args); }
    private static Object execute(Method method, Object target, Object... args){
        try{ return method == null ? null : method.invoke(target, args); }
        catch(ReflectiveOperationException | IllegalArgumentException | LinkageError err){ return null; }
    }
    private static boolean invoke(Object target, String name, Object... args){
        Method method = method(target, name, args.length);
        if(method == null) return false;
        try{ method.invoke(target, args); return true; }
        catch(ReflectiveOperationException | IllegalArgumentException | LinkageError err){ return false; }
    }
}
