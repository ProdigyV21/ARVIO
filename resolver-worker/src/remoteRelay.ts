import { DurableObject } from "cloudflare:workers";
import {
  answerMessage, deviceId, deviceName, goneMessage, MAX_REMOTES, MAX_TVS, parseCommand, parseReport, REMOTE_EXPIRY_HEADER, remotesMessage, stateMessage
} from "./remoteRelayMessages";

type Tv = { role: "tv"; id: string; name: string };
type Remote = { role: "remote"; id: string; expiry: number };

/**
 * Carries the cloud remote of one ARVIO account: commands and questions from remotes to a TV, its
 * answers back to the one that asked, and what each TV is playing to all of them. Nothing is stored;
 * a remote that joins makes the TVs report again.
 *
 * Only a socket opened with a remote ticket can send commands, and only until that ticket expires.
 * Remotes therefore come back with a new one every few minutes, which is when Premium and guest
 * links are checked again.
 */
export class RemoteRelay extends DurableObject {
  constructor(ctx: DurableObjectState, env: unknown) {
    super(ctx, env as never);
    this.ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  /** The Worker has verified the ticket. It sets [REMOTE_EXPIRY_HEADER]: empty for a TV. */
  async fetch(request: Request): Promise<Response> {
    const remoteExpiry = Number(request.headers.get(REMOTE_EXPIRY_HEADER)) || null;
    const query = new URL(request.url).searchParams;
    const role = remoteExpiry === null ? "tv" : "remote";
    const pair = new WebSocketPair();
    let details: Tv | Remote;
    if (remoteExpiry === null) {
      const id = deviceId(query.get("id"));
      if (!id) return new Response(null, { status: 400 });
      details = { role: "tv", id, name: deviceName(query.get("name")) };
      // The same TV coming back replaces its old connection, which may not have noticed it is dead.
      for (const socket of this.sockets("tv")) if ((this.about(socket) as Tv).id === id) this.close(socket, 4000, "Replaced");
    } else {
      details = { role: "remote", id: crypto.randomUUID(), expiry: remoteExpiry };
    }
    const open = this.sockets(role);
    if (open.length >= (role === "tv" ? MAX_TVS : MAX_REMOTES)) this.close(open[0], 1013, "Too many devices");
    this.ctx.acceptWebSocket(pair[1], [role]);
    pair[1].serializeAttachment(details);
    this.countRemotes();
    return new Response(null, { status: 101, webSocket: pair[0], headers: { "sec-websocket-protocol": "arvio-live" } });
  }

  async webSocketMessage(socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
    if (typeof message !== "string") return;
    const from = this.about(socket);
    if (from.role === "tv") {
      const report = parseReport(message);
      if (report?.type === "state") this.tellRemotes(stateMessage(from.id, from.name, report));
      else if (report) this.tellRemotes(answerMessage(from.id, report), report.to);
      return;
    }
    if (this.expired(from)) return this.close(socket, 4001, "Ticket expired");
    const command = parseCommand(message, from.id);
    if (!command) return;
    for (const tv of this.sockets("tv")) if ((this.about(tv) as Tv).id === command.to) this.send(tv, command.command);
  }

  async webSocketClose(socket: WebSocket, code: number): Promise<void> {
    this.close(socket, code === 1005 || code === 1006 ? 1000 : code, "");
    this.left(socket);
  }

  async webSocketError(socket: WebSocket): Promise<void> {
    this.left(socket);
  }

  private left(socket: WebSocket) {
    const who = this.about(socket);
    if (who.role === "remote") return this.countRemotes(socket);
    // Not when the TV is already back on a newer connection.
    const back = this.sockets("tv").some((other) => other !== socket && (this.about(other) as Tv).id === who.id);
    if (!back) this.tellRemotes(goneMessage(who.id));
  }

  private countRemotes(leaving?: WebSocket) {
    const count = this.sockets("remote").filter((socket) => socket !== leaving).length;
    for (const tv of this.sockets("tv")) this.send(tv, remotesMessage(count));
  }

  /** All of them, or only the remote [to]. */
  private tellRemotes(message: string, to?: string) {
    for (const socket of this.sockets("remote")) {
      const remote = this.about(socket) as Remote;
      if (this.expired(remote)) this.close(socket, 4001, "Ticket expired");
      else if (!to || remote.id === to) this.send(socket, message);
    }
  }

  private about = (socket: WebSocket) => socket.deserializeAttachment() as Tv | Remote;
  private expired = (remote: Remote) => remote.expiry * 1000 < Date.now();
  private sockets = (role: "tv" | "remote") => this.ctx.getWebSockets(role).filter((socket) => socket.readyState === WebSocket.OPEN);

  private send(socket: WebSocket, message: string) {
    try { socket.send(message); } catch { /* Already closed. */ }
  }

  private close(socket: WebSocket, code: number, reason: string) {
    try { socket.close(code, reason); } catch { /* Already closed. */ }
  }
}
