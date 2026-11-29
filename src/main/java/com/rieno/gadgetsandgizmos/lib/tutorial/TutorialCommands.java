package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

// /<root> <players> reset_tutorials [tutorial]: make players see first-open tutorials again (permission level 2).
// Each mod names its own root; /gizmos is used while no mod has named one.
public final class TutorialCommands{
    public static final String DEFAULT_ROOT = "gizmos";
    private static final Set<String> ROOTS = new LinkedHashSet<>();

    private TutorialCommands(){}

    // Add a command root for the tutorial commands, such as a mod's own command name; call before the server starts
    public static synchronized void addRoot(String name){
        if(name == null || !name.matches("[a-z0-9_.-]+")) throw new IllegalArgumentException("A command root must be a lowercase command name");
        ROOTS.add(name);
    }

    // The command roots in use
    public static synchronized Set<String> roots(){
        return ROOTS.isEmpty() ? Set.of(DEFAULT_ROOT) : Set.copyOf(ROOTS);
    }

    public static void register(RegisterCommandsEvent evt){
        for(String root : roots()){
            evt.getDispatcher().register(Commands.literal(root).requires(source -> source.hasPermission(2))
                    .then(Commands.argument("players", EntityArgument.players())
                            .then(players(Commands.literal("reset_tutorials")))));
        }
    }

    // Players to reset, then an optional single tutorial
    static ArgumentBuilder<CommandSourceStack, ?> players(ArgumentBuilder<CommandSourceStack, ?> tail){
        return tail.executes(ctx -> reset(ctx, null))
                .then(Commands.argument("tutorial", ResourceLocationArgument.id())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(TutorialData.serverTutorialIds(), builder))
                        .executes(ctx -> reset(ctx, ResourceLocationArgument.getId(ctx, "tutorial"))));
    }

    private static int reset(CommandContext<CommandSourceStack> ctx, ResourceLocation tutorial) throws CommandSyntaxException{
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        for(var player : players) TutorialData.resetHistory(player, tutorial);
        String what = tutorial == null ? "guided tutorials" : "guided tutorial " + tutorial;
        ctx.getSource().sendSuccess(() -> Component.literal("Reset " + what + " for " + (players.size() == 1
                ? players.iterator().next().getGameProfile().getName() : players.size() + " players")), true);
        return players.size();
    }
}
