package de.hallo5000.listener;

import com.velocitypowered.api.event.Continuation;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import de.hallo5000.main.VelocityVersionBouncer;
import net.kyori.adventure.text.Component;

import java.util.*;
import java.util.concurrent.CancellationException;

public class KickedFromServerListener {

    private final VelocityVersionBouncer plugin;

    public KickedFromServerListener(VelocityVersionBouncer plugin){
        this.plugin = plugin;
    }

    @Subscribe
    public void onPlayerKick(KickedFromServerEvent e, Continuation continuation){
        //bouncing if the last matching server didn't work
        if(plugin.clientCache.containsKey(e.getPlayer().getSessionId())){
            plugin.clientCache.get(e.getPlayer().getSessionId()).add(e.getServer());
            RegisteredServer[] serversToExclude = plugin.clientCache.get(e.getPlayer().getSessionId()).toArray(RegisteredServer[]::new);
            plugin.getUtils().findMatchingServer(e.getPlayer(), serversToExclude).whenComplete((newServer, t) -> {
                if(e.getPlayer().isActive()){//not sure if this check is actually needed
                    if(t != null){
                        e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage("no-matching-server-player"))));
                        continuation.resumeWithException(t);
                        return;
                    }
                    if(newServer != null) e.setResult(KickedFromServerEvent.RedirectPlayer.create(newServer, Component.empty()));
                    else e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage("no-matching-server-player"))));
                }
                continuation.resume();
            });
            return;
        }
        // fallback functionality
        //explicit-fallback-server
        if(!plugin.getToml().getString("explicit-fallback-server").equalsIgnoreCase("")){
            Optional<RegisteredServer> fallback = plugin.getServer().getServer(plugin.getToml().getString("explicit-fallback-server"));
            if(fallback.isEmpty()){ //fallback is misconfigured (maybe typo; fallback is not registered)
                if(e.getServerKickReason().isPresent())
                    e.setResult(KickedFromServerEvent.DisconnectPlayer.create(e.getServerKickReason().get().append(Component.text("\n")).append(Component.text(plugin.getMessage("fallback-server-unavailable")))));
                else e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage("fallback-server-unavailable"))));
                plugin.getLogger().info(plugin.getMessage("fallback-server-misconfigured-console"));
                continuation.resume();
                return;
            }
            plugin.getBackendPingService().ping(fallback.get()).whenCompleteAsync(((ping, throwable) -> {
                if(throwable != null){
                    if(!(throwable instanceof CancellationException)) plugin.getLogger().error(plugin.getMessage("ping-error", throwable.getMessage()));

                    if(e.getServerKickReason().isPresent())
                        e.setResult(KickedFromServerEvent.DisconnectPlayer.create(e.getServerKickReason().get().append(Component.text("\n")).append(Component.text(plugin.getMessage("fallback-server-unavailable")))));
                    else e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage("fallback-server-unavailable"))));
                    plugin.getLogger().info(plugin.getMessage("fallback-server-unavailable-console", e.getPlayer().getGameProfile().getName()));

                    continuation.resumeWithException(throwable);
                    return;
                }
                if(ping.isPresent() && !fallback.get().equals(e.getServer())){
                    e.setResult(KickedFromServerEvent.RedirectPlayer.create(fallback.get()));
                }else if(ping.isEmpty()){
                    if(e.getServerKickReason().isPresent())
                        e.setResult(KickedFromServerEvent.DisconnectPlayer.create(e.getServerKickReason().get().append(Component.text("\n")).append(Component.text(plugin.getMessage("fallback-server-unavailable")))));
                    else e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage("fallback-server-unavailable"))));
                    plugin.getLogger().info(plugin.getMessage("fallback-server-unavailable-console", e.getPlayer().getGameProfile().getName()));
                }else{
                    if(e.getServerKickReason().isPresent())
                        e.setResult(KickedFromServerEvent.DisconnectPlayer.create(e.getServerKickReason().get().append(Component.text("\n")).append(Component.text(plugin.getMessage("fallback-server-loop")))));
                    else e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage("fallback-server-loop"))));
                    plugin.getLogger().info(plugin.getMessage("fallback-server-loop-console", e.getPlayer().getGameProfile().getName()));
                }
                continuation.resume();
            }));
            return;
        }
        //fallback-bouncing
        if(plugin.getToml().getBoolean("enable-fallback-bouncing")){
            plugin.getLogger().info(plugin.getMessage("fallback-bouncing"));
            plugin.getUtils().findMatchingServer(e.getPlayer(), e.getServer())
                    .whenComplete((s, t) -> {
                        if(s != null){
                            plugin.getLogger().info(plugin.getMessage("connecting", s.getServerInfo().getName()));
                            e.setResult(KickedFromServerEvent.RedirectPlayer.create(s));
                        }else{
                            if(e.getServerKickReason().isPresent())
                                e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage(
                                        "no-matching-server-args", e.getServerKickReason().get().toString()))));
                            else
                                e.setResult(KickedFromServerEvent.DisconnectPlayer.create(Component.text(plugin.getMessage("no-matching-server"))));
                        }
                        if(t != null) continuation.resumeWithException(t);
                        else continuation.resume();
                    });
            return;
        }
        continuation.resume();
    }
}
