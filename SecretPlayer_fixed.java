package eevee.secretplayer;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.SharedSuggestionProvider;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SecretPlayer implements ModInitializer {
	public static volatile MinecraftServer SERVER;

	private static boolean lastHideTab = false;

	@Override
	public void onInitialize() {
		SecretPlayerGameRules.initialize();

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			SERVER = server;
			SecretPlayerState.load(server);
			lastHideTab = hideTab(server);
			refreshHiddenPlayers(server, lastHideTab);
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SecretPlayerState.save(server);
			SERVER = null;
		});

		ServerTickEvents.END_SERVER_TICK.register(
				SecretPlayer::updateVisibilitySignature
		);

		CommandRegistrationCallback.EVENT.register(
				(dispatcher, registryAccess, environment) ->
						dispatcher.register(
								Commands.literal("secretplayer")
										.requires(Commands.hasPermission(
												Commands.LEVEL_GAMEMASTERS
										))
										.then(Commands.literal("hide")
												.then(Commands.argument(
														"player",
														StringArgumentType.word()
												).executes(context -> {
													var source = context.getSource();
													String name = StringArgumentType.getString(
															context, "player"
													);

													ServerPlayer target = source.getServer()
															.getPlayerList()
															.getPlayerByName(name);

													if (target == null) {
														source.sendFailure(Component.literal(
																"That player is not online. "
																		+ "Use /secretplayer uuid hide <UUID> "
																		+ "for offline players."
														));
														return 0;
													}

													hideUuid(
															source.getServer(),
															target.getUUID(),
															actorOf(source)
													);

													source.sendSuccess(
															() -> Component.literal(
																	"Hidden " + name + "."
															),
															false
													);
													return 1;
												})))
										.then(Commands.literal("show")
												.then(Commands.argument(
														"player",
														StringArgumentType.word()
												).executes(context -> {
													var source = context.getSource();
													String name = StringArgumentType.getString(
															context, "player"
													);

													ServerPlayer target = source.getServer()
															.getPlayerList()
															.getPlayerByName(name);

													if (target == null) {
														source.sendFailure(Component.literal(
																"That player is not online. "
																		+ "Use /secretplayer uuid show <UUID> "
																		+ "for offline players."
														));
														return 0;
													}

													showUuid(
															source.getServer(),
															target.getUUID(),
															actorOf(source)
													);

													source.sendSuccess(
															() -> Component.literal(
																	"Shown " + name + " again."
															),
															false
													);
													return 1;
												})))
										.then(Commands.literal("uuid")
												.then(Commands.literal("hide")
														.then(Commands.argument(
																"uuid",
																StringArgumentType.word()
														).executes(context -> {
															var source = context.getSource();
															UUID uuid = parseUuid(
																	source,
																	StringArgumentType.getString(
																			context, "uuid"
																	)
															);
															if (uuid == null) {
																return 0;
															}
															hideUuid(
																	source.getServer(),
																	uuid,
																	actorOf(source)
															);
															source.sendSuccess(
																	() -> Component.literal(
																			"Hidden UUID " + uuid + "."
																	),
																	false
															);
															return 1;
														}))
												)
												.then(Commands.literal("show")
														.then(Commands.argument(
																"uuid",
																StringArgumentType.word()
														).executes(context -> {
															var source = context.getSource();
															UUID uuid = parseUuid(
																	source,
																	StringArgumentType.getString(
																			context, "uuid"
																	)
															);
															if (uuid == null) {
																return 0;
															}
															showUuid(
																	source.getServer(),
																	uuid,
																	actorOf(source)
															);
															source.sendSuccess(
																	() -> Component.literal(
																			"Shown UUID " + uuid + " again."
																	),
																	false
															);
															return 1;
														}))
												)
										)
										.then(Commands.literal("list")
												.then(Commands.literal("hidden")
														.executes(context -> listPlayers(context.getSource(), true)))
												.then(Commands.literal("visible")
														.executes(context -> listPlayers(context.getSource(), false))))
										.then(Commands.literal("info")
												.then(Commands.argument("player", StringArgumentType.word())
														.suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(allOnlineNames(ctx), builder))
														.executes(context -> infoPlayer(context))))
										.then(Commands.literal("status")
												.executes(context -> status(context.getSource())))
										.then(Commands.literal("reload")
												.executes(context -> reloadCmd(context)))
										.then(Commands.literal("hide")
												.then(Commands.argument("player", StringArgumentType.word())
														.suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(hideOnlineNames(ctx), builder))
														.executes(context -> hidePlayer(context))))
										.then(Commands.literal("show")
												.then(Commands.argument("player", StringArgumentType.word())
														.suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(showOnlineNames(ctx), builder))
														.executes(context -> showPlayer(context))))
						)
		);
	}

	private static UUID parseUuid(
			CommandSourceStack source,
			String value
	) {
		try {
			return UUID.fromString(value);
		} catch (IllegalArgumentException e) {
			source.sendFailure(Component.literal(
					"Invalid UUID. Use the full UUID, for example "
							+ "123e4567-e89b-12d3-a456-426614174000"
			));
			return null;
		}
	}

	public static boolean hideFromOperators(MinecraftServer server) {
		return server.overworld()
				.getGameRules()
				.get(SecretPlayerGameRules.HIDE_FROM_OPERATORS);
	}

	public static boolean hideTab(MinecraftServer server) {
		return server.overworld()
				.getGameRules()
				.get(SecretPlayerGameRules.HIDE_TAB);
	}

	public static boolean hidePing(MinecraftServer server) {
		return server.overworld()
				.getGameRules()
				.get(SecretPlayerGameRules.HIDE_PING);
	}

	public static boolean hideList(MinecraftServer server) {
		return server.overworld()
				.getGameRules()
				.get(SecretPlayerGameRules.HIDE_LIST);
	}

	public static boolean hideMessages(MinecraftServer server) {
		return server.overworld()
				.getGameRules()
				.get(SecretPlayerGameRules.HIDE_MESSAGES);
	}

	private static String actorOf(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		return player != null
				? player.getName().getString()
				: "CONSOLE";
	}

	private static String describeTarget(MinecraftServer server, UUID uuid) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		return player != null
				? uuid + " (" + player.getName().getString() + ")"
				: uuid.toString();
	}

	private static void hideUuid(
			MinecraftServer server,
			UUID uuid,
			String actor
	) {
		SecretPlayerState.HIDDEN.add(uuid);
		SecretPlayerState.save(server);
		SecretPlayerState.appendAudit(
				server,
				actor,
				"HIDE",
				describeTarget(server, uuid)
		);

		if (!hideTab(server)) {
			return;
		}

		for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
			if (viewer.getUUID().equals(uuid)) {
				continue;
			}
			viewer.connection.send(
					new net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket(
							List.of(uuid)
					)
			);
		}
	}

	private static void showUuid(
			MinecraftServer server,
			UUID uuid,
			String actor
	) {
		SecretPlayerState.HIDDEN.remove(uuid);
		SecretPlayerState.save(server);
		SecretPlayerState.appendAudit(
				server,
				actor,
				"SHOW",
				describeTarget(server, uuid)
		);

		ServerPlayer target = server.getPlayerList().getPlayer(uuid);
		if (target == null) {
			return;
		}

		if (!hideTab(server)) {
			return;
		}

		net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket packet =
				net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
						.createPlayerInitializing(
								List.of(target)
						);

		for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
			viewer.connection.send(packet);
		}
	}

	private static void updateVisibilitySignature(
			MinecraftServer server
	) {
		boolean current = hideTab(server);

		if (current == lastHideTab) {
			return;
		}

		lastHideTab = current;
		refreshHiddenPlayers(server, current);
	}

	private static void refreshHiddenPlayers(
			MinecraftServer server,
			boolean hideTab
	) {
		for (UUID uuid : SecretPlayerState.HIDDEN) {
			ServerPlayer target = server.getPlayerList().getPlayer(uuid);
			if (target == null) {
				continue;
			}

			if (hideTab) {
				for (ServerPlayer viewer :
						server.getPlayerList().getPlayers()) {
					if (!viewer.getUUID().equals(uuid)) {
						viewer.connection.send(
								new net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket(
										List.of(uuid)
								)
						);
					}
				}
			} else {
				net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket packet =
						net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
								.createPlayerInitializing(
										List.of(target)
								);

				for (ServerPlayer viewer :
						server.getPlayerList().getPlayers()) {
					viewer.connection.send(packet);
				}
			}
		}
	}

	private static int listPlayers(CommandSourceStack source, boolean hiddenOnly) {
		List<ServerPlayer> all = source.getServer().getPlayerList().getPlayers();
		List<ServerPlayer> filtered = new ArrayList<>();
		int onlineCount = all.size();
		int visibleCount = 0;
		int hiddenCount = 0;

		for (ServerPlayer player : all) {
			boolean isHidden = SecretPlayerState.HIDDEN.contains(player.getUUID());
			if (hiddenOnly && !isHidden) continue;
			if (!hiddenOnly && isHidden) continue;

			filtered.add(player);
			if (isHidden) {
				hiddenCount++;
			} else {
				visibleCount++;
			}
		}

		for (ServerPlayer player : filtered) {
			boolean isHidden = SecretPlayerState.HIDDEN.contains(player.getUUID());
			String displayName = player.getName().getString();
			ChatFormatting nameColor = isHidden ? ChatFormatting.RED : ChatFormatting.GREEN;
			String statusText = isHidden ? "HIDDEN" : "VISIBLE";

			source.sendSuccess(
					() -> {
						MutableComponent line = Component.literal(displayName)
								.append(" — ONLINE — ")
								.append(statusText)
								.withStyle(nameColor);
						// Add click event to suggest hide/show
						if (isHidden) {
							line = line.withStyle(style -> style
									.withClickEvent(new ClickEvent.SuggestCommand(
											"/secretplayer show " + displayName)));
						} else {
							line = line.withStyle(style -> style
									.withClickEvent(new ClickEvent.SuggestCommand(
											"/secretplayer hide " + displayName)));
						}
						return line;
					},
					false
			);
		}

		return 1;
	}

	private static int infoPlayer(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String playerName = StringArgumentType.getString(context, "player");
		ServerPlayer target = context.getSource().getServer()
				.getPlayerList().getPlayerByName(playerName);

		if (target == null) {
			context.getSource().sendFailure(Component.literal(
					"That player is not online. Use /secretplayer status for server state."));
			return 0;
		}

		boolean isHidden = SecretPlayerState.HIDDEN.contains(target.getUUID());
		MinecraftServer server = context.getSource().getServer();
		boolean isOp = true;
		String info = "Player: " + target.getName().getString()
				+ " (" + target.getUUID() + ")\nHidden: " + (isHidden ? "yes" : "no")
				+ "\nOperator: " + (isOp ? "yes" : "no");
		context.getSource().sendSuccess(() -> Component.literal(info), false);
		return 1;
	}

	private static int status(CommandSourceStack source) {
		MinecraftServer server = source.getServer();
		StringBuilder sb = new StringBuilder();
		sb.append("=== SecretPlayer Status ===\n");
		sb.append("Gamerules:\n");
		sb.append("  secretplayer:hide_from_operators = ")
				.append(hideFromOperators(server)).append("\n");
		sb.append("  secretplayer:hide_tab            = ")
				.append(hideTab(server)).append("\n");
		sb.append("  secretplayer:hide_ping           = ")
				.append(hidePing(server)).append("\n");
		sb.append("  secretplayer:hide_list           = ")
				.append(hideList(server)).append("\n");
		sb.append("  secretplayer:hide_messages       = ")
				.append(hideMessages(server)).append("\n");
		sb.append("Hidden UUID count: ").append(SecretPlayerState.HIDDEN.size()).append("\n");
		sb.append("Online players: ")
				.append(server.getPlayerList().getPlayerCount()).append("\n");
		sb.append("State file: secretplayer-hidden.txt");
		source.sendSuccess(() -> Component.literal(sb.toString()), false);
		return 1;
	}

	private static int reloadCmd(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		MinecraftServer server = context.getSource().getServer();
		int result = SecretPlayerState.reload(server);

		if (result >= 0) {
			refreshHiddenPlayers(server, hideTab(server));
			context.getSource().sendSuccess(
					() -> Component.literal("Reloaded " + result + " hidden UUID(s)."),
					false);
		} else {
			context.getSource().sendFailure(
					Component.literal("Failed to reload secretplayer-hidden.txt; previous state preserved."));
		}
		return 1;
	}

	private static int hidePlayer(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String playerName = StringArgumentType.getString(context, "player");
		ServerPlayer target = context.getSource().getServer()
				.getPlayerList().getPlayerByName(playerName);

		if (target == null) {
			context.getSource().sendFailure(Component.literal(
					"That player is not online. Use /secretplayer show <player> to unhide."));
			return 0;
		}

		hideUuid(context.getSource().getServer(), target.getUUID(),
				actorOf(context.getSource()));
		context.getSource().sendSuccess(
				() -> Component.literal("Hidden " + playerName + "."),
				false);
		return 1;
	}

	private static int showPlayer(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String playerName = StringArgumentType.getString(context, "player");
		ServerPlayer target = context.getSource().getServer()
				.getPlayerList().getPlayerByName(playerName);

		if (target == null) {
			context.getSource().sendFailure(Component.literal(
					"That player is not online. Use /secretplayer hide <player> to hide."));
			return 0;
		}

		showUuid(context.getSource().getServer(), target.getUUID(),
				actorOf(context.getSource()));
		context.getSource().sendSuccess(
				() -> Component.literal("Shown " + playerName + " again."),
				false);
		return 1;
	}

	private static List<String> allOnlineNames(CommandContext<CommandSourceStack> ctx) {
		List<String> names = new ArrayList<>();
		for (ServerPlayer player : ctx.getSource().getServer().getPlayerList().getPlayers()) {
			names.add(player.getName().getString());
		}
		return names;
	}

	private static List<String> hideOnlineNames(CommandContext<CommandSourceStack> ctx) {
		List<String> names = new ArrayList<>();
		for (ServerPlayer player : ctx.getSource().getServer().getPlayerList().getPlayers()) {
			if (!SecretPlayerState.HIDDEN.contains(player.getUUID())) {
				names.add(player.getName().getString());
			}
		}
		return names;
	}

	private static List<String> showOnlineNames(CommandContext<CommandSourceStack> ctx) {
		List<String> names = new ArrayList<>();
		for (ServerPlayer player : ctx.getSource().getServer().getPlayerList().getPlayers()) {
			if (SecretPlayerState.HIDDEN.contains(player.getUUID())) {
				names.add(player.getName().getString());
			}
		}
		return names;
	}
}