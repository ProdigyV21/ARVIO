import { DurableObject } from "cloudflare:workers";
import { changeMessage, peersMessage, MAX_DEVICES, PING, PONG } from "./accountLiveMessages";

/**
 * The live channel of one ARVIO account: every signed-in device that is in use keeps a WebSocket
 * here, and the auth site reports each saved change, which is passed on to all of them. Nothing is
 * stored. A message says that the account changed, not what: the devices read that themselves with
 * their own login.
 *
 * The sockets hibernate, so an account costs something only at the moment something happens.
 */
export class AccountLive extends DurableObject {
  constructor(ctx: DurableObjectState, env: unknown) {
    super(ctx, env as never);
    // Keep-alives are answered without waking this object.
    this.ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair(PING, PONG));
  }

  async fetch(request: Request): Promise<Response> {
    if (request.headers.get("upgrade")?.toLowerCase() !== "websocket") return new Response(null, { status: 426 });
    const pair = new WebSocketPair();
    const open = this.ctx.getWebSockets();
    // A forgotten socket makes room; the device behind it reconnects if it is still there.
    if (open.length >= MAX_DEVICES) this.close(open[0], 1013, "Too many devices");
    this.ctx.acceptWebSocket(pair[1]);
    this.sendPeers();
    return new Response(null, { status: 101, webSocket: pair[0], headers: { "sec-websocket-protocol": "arvio-live" } });
  }

  /** Returns how many devices were told. */
  async changed(change: { revision: string | null; origin: string | null; kind: string }): Promise<number> {
    const message = changeMessage(change);
    let told = 0;
    for (const socket of this.ctx.getWebSockets()) if (this.send(socket, message)) told += 1;
    return told;
  }

  async webSocketMessage(): Promise<void> {
    // Devices only listen here.
  }

  async webSocketClose(socket: WebSocket, code: number): Promise<void> {
    this.close(socket, code === 1005 || code === 1006 ? 1000 : code, "");
    this.sendPeers(socket);
  }

  async webSocketError(socket: WebSocket): Promise<void> {
    this.sendPeers(socket);
  }

  /** How many other devices are listening: with none, a device tells the server not to bother. */
  private sendPeers(leaving?: WebSocket) {
    const sockets = this.ctx.getWebSockets().filter((socket) => socket !== leaving && socket.readyState === WebSocket.OPEN);
    for (const socket of sockets) this.send(socket, peersMessage(sockets.length - 1));
  }

  private send(socket: WebSocket, message: string): boolean {
    try {
      socket.send(message);
      return true;
    } catch {
      return false;
    }
  }

  private close(socket: WebSocket, code: number, reason: string) {
    try {
      socket.close(code, reason);
    } catch {
      // Already closed.
    }
  }
}
