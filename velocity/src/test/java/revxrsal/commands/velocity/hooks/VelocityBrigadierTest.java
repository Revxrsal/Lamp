package revxrsal.commands.velocity.hooks;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.tree.CommandNode;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.permission.Tristate;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.audience.MessageType;
import net.kyori.adventure.identity.Identity;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import revxrsal.commands.Lamp;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Flag;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.annotation.Subcommand;
import revxrsal.commands.annotation.Suggest;
import revxrsal.commands.annotation.Switch;
import revxrsal.commands.velocity.VelocityLamp;
import revxrsal.commands.velocity.VelocityVisitors;
import revxrsal.commands.velocity.actor.VelocityCommandActor;
import revxrsal.commands.velocity.annotation.CommandPermission;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class VelocityBrigadierTest {

    private CommandDispatcher<CommandSource> dispatcher;
    private ProxyServer server;
    private Lamp<VelocityCommandActor> lamp;
    private TestConsoleSource console;
    private List<String> ran;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher<>();
        server = createStubServer(dispatcher);
        lamp = VelocityLamp.builder(new Object(), server).build();
        console = new TestConsoleSource(null);
        ran = new ArrayList<>();
    }

    private void register(Object... commands) {
        lamp.register(commands);
        lamp.accept(VelocityVisitors.brigadier(server));
    }

    /**
     * Mirrors {@code VelocityCommandManager#executeImmediately0}: Brigadier's
     * {@code dispatcherUnknownCommand()} returns {@code false} (forwarded to backend /
     * console prints "That command does not exist."), whereas any executed command
     * returning a value other than {@link BrigadierCommand#FORWARD} returns {@code true}.
     */
    private boolean executeLikeVelocity(CommandSource source, String input) throws CommandSyntaxException {
        ParseResults<CommandSource> parsed = dispatcher.parse(input, source);
        try {
            return dispatcher.execute(parsed) != BrigadierCommand.FORWARD;
        } catch (CommandSyntaxException e) {
            if (e.getType().equals(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand())) {
                return false;
            }
            throw e;
        }
    }

    @Test
    void missingRequiredArgumentWithOptionalArgumentInvokesLampHandler() throws Exception {
        register(new SkinCommand());

        assertTrue(executeLikeVelocity(console, "skin set"),
                "Incomplete command must be handled by Lamp instead of reporting unknown command");
        assertTrue(ran.isEmpty());
        assertEquals(1, console.messages.size());
        assertTrue(console.messages.get(0).contains("Required parameter is missing"), console.messages.get(0));
        assertTrue(console.messages.get(0).contains("skinName"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "skin"),
                "Root command without subcommand must be handled by Lamp instead of reporting unknown command");
        assertTrue(ran.isEmpty());
        assertEquals(1, console.messages.size());
        assertTrue(console.messages.get(0).contains("set"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "skin set alex"));
        assertEquals(Collections.singletonList("set:alex:null"), ran);
        assertTrue(console.messages.isEmpty());

        ran.clear();
        assertTrue(executeLikeVelocity(console, "skin set alex steve"));
        assertEquals(Collections.singletonList("set:alex:steve"), ran);
        assertTrue(console.messages.isEmpty());
    }

    @Test
    void missingIntermediateRequiredArgumentsInvokeLampHandler() throws Exception {
        register(new Object() {
            @Command("give")
            void give(VelocityCommandActor actor, @Named("target") String target, @Named("item") String item, @Named("amount") int amount) {
                ran.add(target + ":" + item + ":" + amount);
            }
        });

        assertTrue(executeLikeVelocity(console, "give"));
        assertTrue(console.messages.get(0).contains("target"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "give steve"));
        assertTrue(console.messages.get(0).contains("item"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "give steve diamond"));
        assertTrue(console.messages.get(0).contains("amount"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "give steve diamond 5"));
        assertEquals(Collections.singletonList("steve:diamond:5"), ran);
        assertTrue(console.messages.isEmpty());
    }

    @Test
    void permissionsArePreservedOnRootAndSubcommandNodes() throws Exception {
        register(new PermissionedSkinCommand());

        TestConsoleSource noPerm = new TestConsoleSource(Collections.emptySet());
        assertFalse(executeLikeVelocity(noPerm, "skin set"),
                "Sender without any permission under 'skin' should not execute the command");
        assertTrue(noPerm.messages.isEmpty());

        TestConsoleSource infoOnly = new TestConsoleSource(Collections.singleton("skin.info"));
        assertTrue(executeLikeVelocity(infoOnly, "skin info"));
        assertEquals(Collections.singletonList("info"), ran);

        ran.clear();
        infoOnly.messages.clear();
        CommandSyntaxException syntax = assertThrows(CommandSyntaxException.class,
                () -> executeLikeVelocity(infoOnly, "skin set"));
        assertEquals(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument(), syntax.getType());
        assertTrue(ran.isEmpty());

        TestConsoleSource setPerm = new TestConsoleSource(Collections.singleton("skin.set"));
        assertTrue(executeLikeVelocity(setPerm, "skin set"));
        assertEquals(1, setPerm.messages.size());
        assertTrue(setPerm.messages.get(0).contains("skinName"), setPerm.messages.get(0));
    }

    @Test
    void customSuggestionsArePreserved() throws Exception {
        register(new Object() {
            @Command("skin set")
            void set(
                    VelocityCommandActor actor,
                    @Named("skinName") @Suggest({"alex", "steve"}) String skinName,
                    @Named("playerName") @Optional String playerName
            ) {
                ran.add(skinName + ":" + playerName);
            }
        });

        Suggestions suggestions = dispatcher.getCompletionSuggestions(dispatcher.parse("skin set ", console)).get();
        List<String> texts = suggestions.getList().stream()
                .map(Suggestion::getText)
                .collect(Collectors.toList());
        assertEquals(Arrays.asList("alex", "steve"), texts);
    }

    @Test
    void requiredFlagAndManyFlagsDagWorkProperly() throws Exception {
        register(new Object() {
            @Command("ban")
            void ban(VelocityCommandActor actor, @Named("player") String player, @Flag("reason") String reason) {
                ran.add(player + ":" + reason);
            }

            @Command("many")
            void many(
                    VelocityCommandActor actor,
                    @Named("target") String target,
                    @Switch("a") boolean a,
                    @Switch("b") boolean b,
                    @Switch("c") boolean c,
                    @Switch("d") boolean d,
                    @Switch("e") boolean e
            ) {
                ran.add(target + ":" + a + b + c + d + e);
            }
        });

        assertTrue(executeLikeVelocity(console, "ban"));
        assertTrue(console.messages.get(0).contains("player"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "ban steve"));
        assertTrue(console.messages.get(0).contains("reason"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "ban steve --reason"));
        assertTrue(ran.isEmpty());

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "ban steve --reason griefing"));
        assertEquals(Collections.singletonList("steve:griefing"), ran);

        ran.clear();
        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "many"));
        assertTrue(console.messages.get(0).contains("target"), console.messages.get(0));

        console.messages.clear();
        assertTrue(executeLikeVelocity(console, "many steve --a --e"));
        assertEquals(Collections.singletonList("steve:truefalsefalsefalsetrue"), ran);
    }

    @Test
    void literalSiblingOverloadDelegatesToLamp() throws Exception {
        register(new Object() {
            @Command("skin set")
            void set(VelocityCommandActor actor, @Named("skinName") String skinName) {
                ran.add("set:" + skinName);
            }

            @Command("skin")
            void view(VelocityCommandActor actor, @Named("player") String player) {
                ran.add("view:" + player);
            }
        });

        assertTrue(executeLikeVelocity(console, "skin set"));
        assertEquals(Collections.singletonList("view:set"), ran);
    }

    @Test
    void unregisteredRootCommandStillReturnsUnknown() throws Exception {
        register(new SkinCommand());

        assertFalse(executeLikeVelocity(console, "unknown"));
        assertTrue(console.messages.isEmpty());
    }

    @Test
    void multipleSubcommandsReportDidYouMeanInsteadOfUnknownCommand() throws Exception {
        register(new PermissionedSkinCommand());

        assertTrue(executeLikeVelocity(console, "skin"));
        assertTrue(ran.isEmpty());
        assertFalse(console.messages.isEmpty());
        assertTrue(console.messages.stream().anyMatch(m -> m.contains("Did you mean")), console.messages.toString());
    }

    @Command("skin")
    public class SkinCommand {
        @Subcommand("set")
        public void setSubCommand(
                VelocityCommandActor actor,
                @Named("skinName") String skinName,
                @Named("playerName") @Optional String playerName
        ) {
            ran.add("set:" + skinName + ":" + playerName);
        }
    }

    @Command("skin")
    public class PermissionedSkinCommand {
        @Subcommand("set")
        @CommandPermission("skin.set")
        public void set(VelocityCommandActor actor, @Named("skinName") String skinName, @Named("playerName") @Optional String playerName) {
            ran.add("set:" + skinName + ":" + playerName);
        }

        @Subcommand("info")
        @CommandPermission("skin.info")
        public void info(VelocityCommandActor actor) {
            ran.add("info");
        }
    }

    private static ProxyServer createStubServer(CommandDispatcher<CommandSource> dispatcher) {
        CommandManager commandManager = (CommandManager) Proxy.newProxyInstance(
                CommandManager.class.getClassLoader(),
                new Class<?>[]{CommandManager.class},
                (proxy, method, args) -> {
                    if ("metaBuilder".equals(method.getName())) {
                        String alias = args[0] instanceof BrigadierCommand
                                ? ((BrigadierCommand) args[0]).getNode().getName()
                                : (String) args[0];
                        return new StubCommandMetaBuilder(alias);
                    }
                    if ("register".equals(method.getName())) {
                        for (Object arg : args) {
                            if (arg instanceof BrigadierCommand) {
                                dispatcher.getRoot().addChild(((BrigadierCommand) arg).getNode());
                            }
                        }
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );

        return (ProxyServer) Proxy.newProxyInstance(
                ProxyServer.class.getClassLoader(),
                new Class<?>[]{ProxyServer.class},
                (proxy, method, args) -> {
                    if ("getCommandManager".equals(method.getName())) {
                        return commandManager;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );
    }

    private static final class StubCommandMetaBuilder implements CommandMeta.Builder {
        private final List<String> aliases = new ArrayList<>();

        private StubCommandMetaBuilder(String alias) {
            aliases.add(alias);
        }

        @Override
        public CommandMeta.Builder aliases(String... aliases) {
            Collections.addAll(this.aliases, aliases);
            return this;
        }

        @Override
        public CommandMeta.Builder hint(CommandNode<CommandSource> node) {
            return this;
        }

        @Override
        public CommandMeta build() {
            return new CommandMeta() {
                @Override
                public Collection<String> getAliases() {
                    return aliases;
                }

                @Override
                public Collection<CommandNode<CommandSource>> getHints() {
                    return Collections.emptyList();
                }
            };
        }
    }

    private static final class TestConsoleSource implements ConsoleCommandSource {
        private final Set<String> permissions;
        private final List<String> messages = new ArrayList<>();

        private TestConsoleSource(Set<String> permissions) {
            this.permissions = permissions == null ? null : new HashSet<>(permissions);
        }

        @Override
        public Tristate getPermissionValue(String permission) {
            if (permissions == null)
                return Tristate.TRUE;
            return Tristate.fromBoolean(permissions.contains(permission));
        }

        @Override
        public void sendMessage(@NotNull Identity source, @NotNull Component message, @NotNull MessageType type) {
            messages.add(LegacyComponentSerializer.legacyAmpersand().serialize(message));
        }
    }
}
