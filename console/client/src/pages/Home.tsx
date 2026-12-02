import {
  Activity,
  AlertTriangle,
  Bell,
  Check,
  ChevronDown,
  Clock3,
  Command,
  Copy,
  Database,
  Download,
  Gauge,
  LockKeyhole,
  Network,
  Pause,
  Play,
  Radar,
  RefreshCw,
  Search,
  Shield,
  ShieldAlert,
  TerminalSquare,
  UserRound,
  Users,
  X,
  Zap,
} from "lucide-react";
import { useCallback, useEffect, useRef, useState } from "react";

type Stats = {
  totalRequests: number;
  blockedCount: number;
  rateLimitedCount: number;
  riskBlockedCount: number;
  flaggedCount: number;
  hotlistSize: number;
};
type RedisTopology = { status: string; pingMs: number; version: string; uptimeSeconds: number; role: string; connectedClients: number; usedMemoryHuman: string; totalConnectionsReceived: number; totalCommandsProcessed: number; databaseKeys: number };

type RiskClassification = "LOW" | "MEDIUM" | "HIGH";
type HotlistEntry = { username: string; score: number; classification: RiskClassification };
type LoginEvent = { timestamp: string; ip: string; deviceId: string; result: string };
type EventGroup = { username: string; events: LoginEvent[] };
type ApiState = "loading" | "connected" | "disconnected";
type DemoMode = "normal" | "attack" | "stuffing";

const API_BASE = (import.meta.env.VITE_CACHEGUARD_API_URL ?? "").replace(/\/$/, "");
const SAMPLE_COMMANDS: Record<DemoMode, string> = {
  normal: "py -3 scripts/load_test.py --normal --url http://localhost:8080",
  attack: "py -3 scripts/load_test.py --attack --url http://localhost:8080",
  stuffing: "py -3 scripts/load_test.py --stuffing --count 4 --url http://localhost:8080",
};

async function getJson<T>(path: string, signal: AbortSignal): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, { signal, headers: { Accept: "application/json" } });
  if (!response.ok) throw new Error(`${path} returned HTTP ${response.status}`);
  return response.json() as Promise<T>;
}

function useCacheGuardData(paused: boolean) {
  const [stats, setStats] = useState<Stats | null>(null);
  const [hotlist, setHotlist] = useState<HotlistEntry[]>([]);
  const [eventGroups, setEventGroups] = useState<EventGroup[]>([]);
  const [redisTopology, setRedisTopology] = useState<RedisTopology | null>(null);
  const [state, setState] = useState<ApiState>("loading");
  const [error, setError] = useState("");
  const [lastUpdated, setLastUpdated] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const inFlight = useRef(false);
  const activeController = useRef<AbortController | null>(null);

  const refresh = useCallback(async () => {
    if (inFlight.current) return;
    inFlight.current = true;
    setRefreshing(true);
    const controller = new AbortController();
    activeController.current = controller;
    const timeout = window.setTimeout(() => controller.abort(), 5000);
    try {
      const [nextStats, topology, hotlistPayload] = await Promise.all([
        getJson<Stats>("/api/stats", controller.signal),
        getJson<RedisTopology>("/api/redis/topology", controller.signal),
        getJson<{ count: number; entries: HotlistEntry[] }>("/api/hotlist?top=10", controller.signal),
      ]);
      if (!Number.isFinite(nextStats.totalRequests) || !Number.isFinite(nextStats.blockedCount) ||
          !Number.isFinite(nextStats.rateLimitedCount) || !Number.isFinite(nextStats.riskBlockedCount) ||
          !Number.isFinite(nextStats.flaggedCount) || !Number.isFinite(nextStats.hotlistSize) ||
          !Array.isArray(hotlistPayload.entries) || !hotlistPayload.entries.every((entry) =>
            typeof entry.username === "string" && Number.isFinite(entry.score) &&
            ["LOW", "MEDIUM", "HIGH"].includes(entry.classification),
          )) throw new Error("Backend returned an unexpected response shape");

      const nextHotlist = hotlistPayload.entries;
      const nextEvents = await Promise.all(nextHotlist.slice(0, 5).map(async ({ username }) => {
        const payload = await getJson<{ username: string; count: number; events: LoginEvent[] }>(
          `/api/events/${encodeURIComponent(username)}?limit=5`, controller.signal,
        );
        if (!Array.isArray(payload.events)) throw new Error("Backend returned an unexpected event response shape");
        return { username, events: payload.events };
      }));
      setStats(nextStats);
      setRedisTopology(topology);
      setHotlist(nextHotlist);
      setEventGroups(nextEvents);
      setState("connected");
      setError("");
      setLastUpdated(new Date().toLocaleTimeString());
    } catch (cause) {
      setState("disconnected");
      setStats(null);
      setRedisTopology(null);
      setHotlist([]);
      setEventGroups([]);
      setError(cause instanceof Error && cause.name === "AbortError"
        ? "The API request timed out. Check that Spring Boot and Redis are running, then retry."
        : cause instanceof Error ? cause.message : "Could not reach the CacheGuard API.");
    } finally {
      window.clearTimeout(timeout);
      inFlight.current = false;
      activeController.current = null;
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    if (paused) {
      activeController.current?.abort();
      return;
    }
    void refresh();
    const interval = window.setInterval(() => void refresh(), 10000);
    return () => {
      window.clearInterval(interval);
      activeController.current?.abort();
    };
  }, [paused, refresh]);

  return { stats, hotlist, eventGroups, redisTopology, state, error, lastUpdated, refreshing, refresh };
}

function Metric({ label, value, note, icon: Icon }: { label: string; value: string; note: string; icon: typeof Activity }) {
  return <article className="glass p-5">
    <div className="flex items-center justify-between"><p className="eyebrow">{label}</p><Icon size={17} className="text-[#61d7ff]" /></div>
    <p className="display-font mt-4 text-3xl font-semibold text-[#eef8ee]">{value}</p>
    <p className="mt-2 text-xs text-[#8997b0]">{note}</p>
  </article>;
}

function RunSampleDialog({ onClose, onRefresh }: { onClose: () => void; onRefresh: () => void }) {
  const [mode, setMode] = useState<DemoMode>("stuffing");
  const [sampleUsername] = useState(() => `cacheguard-sample-${crypto.randomUUID().slice(0, 8)}`);
  const [copied, setCopied] = useState(false);
  const command = mode === "stuffing"
    ? `${SAMPLE_COMMANDS[mode]} --username ${sampleUsername}`
    : SAMPLE_COMMANDS[mode];
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(command);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };
  return <div role="presentation" className="command-overlay" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}>
    <section role="dialog" aria-modal="true" aria-labelledby="sample-title" className="command-panel p-5 text-[#dce8dd]">
      <div className="flex items-center justify-between"><div><p className="eyebrow">Local demo harness</p><h2 id="sample-title" className="display-font mt-1 text-xl font-bold">Run a sample</h2></div><button aria-label="Close" onClick={onClose} className="icon-button h-8 w-8 rounded-lg"><X size={15} /></button></div>
      <p className="mt-4 text-sm leading-6 text-[#9aa9a5]">This page does not start a process. Run the command below in PowerShell from the repository folder after the Spring Boot app and Redis Stack are running.</p>
      <label htmlFor="demo-mode" className="eyebrow mt-5 block">Scenario</label>
      <select id="demo-mode" value={mode} onChange={(event) => { setMode(event.target.value as DemoMode); setCopied(false); }} className="glass-soft mt-2 w-full rounded-lg px-3 py-2 text-sm text-[#eaf4eb]">
        <option value="normal">Normal traffic</option><option value="attack">Rate-limit burst</option><option value="stuffing">Credential-stuffing demo</option>
      </select>
      <pre className="mt-3 overflow-x-auto rounded-lg border border-white/10 bg-black/30 p-3 text-xs text-[#a8eaff]"><code>{command}</code></pre>
      <div className="mt-3 flex flex-wrap gap-2"><button onClick={() => void copy()} className="glass-soft flex items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold"><Copy size={14} />{copied ? "Copied" : "Copy command"}</button><button onClick={() => { onRefresh(); onClose(); }} className="glass-soft flex items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold"><RefreshCw size={14} />Refresh dashboard after the run</button></div>
      <p className="mt-4 text-xs leading-5 text-[#8997b0]">The command prints HTTP status counts. The stuffing mode also checks whether its target account appears in <code>/api/hotlist</code>. Fake source IPs need trusted-proxy mode enabled in development.</p>
    </section>
  </div>;
}

function CommandPalette({ onClose, onSample, onRefresh }: { onClose: () => void; onSample: () => void; onRefresh: () => void }) {
  const commands = [
    { label: "Go to request metrics", action: () => document.getElementById("traffic")?.scrollIntoView({ behavior: "smooth" }) },
    { label: "Go to risk hotlist", action: () => document.getElementById("hotlist")?.scrollIntoView({ behavior: "smooth" }) },
    { label: "Go to login events", action: () => document.getElementById("events")?.scrollIntoView({ behavior: "smooth" }) },
    { label: "Refresh dashboard", action: onRefresh },
    { label: "Show sample commands", action: onSample },
  ];
  return <div role="presentation" className="command-overlay" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}><section role="dialog" aria-modal="true" aria-label="Command palette" className="command-panel p-3">{commands.map(({ label, action }) => <button key={label} onClick={() => { action(); onClose(); }} className="flex w-full items-center gap-3 rounded-lg px-3 py-3 text-left text-sm text-[#becbc3] hover:bg-white/[.06]"><Command size={15} className="text-[#61d7ff]" />{label}</button>)}</section></div>;
}

function exportHotlist(entries: HotlistEntry[]) {
  const escape = (value: string | number) => `"${String(value).replaceAll('"', '""')}"`;
  const csv = ["username,score,classification", ...entries.map((entry) =>
    `${escape(entry.username)},${escape(entry.score)},${escape(entry.classification)}`,
  )].join("\r\n");
  const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" }));
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = "cacheguard-hotlist.csv";
  anchor.click();
  URL.revokeObjectURL(url);
}

export default function Home() {
  const [paused, setPaused] = useState(false);
  const [showSample, setShowSample] = useState(false);
  const [showCommand, setShowCommand] = useState(false);
  const [showEvents, setShowEvents] = useState(false);
  const { stats, hotlist, eventGroups, redisTopology, state, error, lastUpdated, refreshing, refresh } = useCacheGuardData(paused);
  const statusText = state === "connected" ? `API connected · updated ${lastUpdated}` : state === "loading" ? "Connecting to API…" : "Backend disconnected";
  const number = (value: number | undefined) => value === undefined ? "Unavailable" : value.toLocaleString();

  return <div className="app-shell min-h-screen text-[#e6edf8]"><div className="mesh-field" />
    <aside className="sidebar-shell fixed inset-y-0 left-0 z-20 flex w-[230px] flex-col border-r border-white/[.07] bg-[#090d19]/90 px-4 py-5 backdrop-blur-xl">
      <div className="flex items-center gap-3 px-2"><span className="grid h-9 w-9 place-items-center rounded-xl border border-cyan-200/30 bg-cyan-300/10 text-cyan-200"><Shield size={19} /></span><div className="sidebar-copy"><p className="display-font font-bold text-[#eef8ee]">CacheGuard</p><p className="eyebrow mt-1">Security console</p></div></div>
      <nav aria-label="Dashboard sections" className="mt-10 space-y-1"><a className="nav-button active" href="#overview"><Radar size={16} /><span className="sidebar-copy">Overview</span></a><a className="nav-button" href="#traffic"><Gauge size={16} /><span className="sidebar-copy">Request metrics</span></a><a className="nav-button" href="#hotlist"><ShieldAlert size={16} /><span className="sidebar-copy">Risk hotlist</span></a><a className="nav-button" href="#events"><Activity size={16} /><span className="sidebar-copy">Login events</span></a></nav>
      <a className="nav-button mt-8" href="#redis-topology"><Database size={16} /><span className="sidebar-copy">Redis topology</span></a>
      <div className="sidebar-copy mt-auto rounded-xl border border-white/10 bg-white/[.03] p-3"><p className="eyebrow">Protection status</p><p className="mt-2 text-xs text-[#8997b0]">Not exposed by the API</p></div>
    </aside>
    <div className="main-shell relative ml-[230px] min-h-screen">
      <header className="sticky top-0 z-10 flex min-h-[68px] items-center gap-3 border-b border-white/[.07] bg-[#080c15]/85 px-5 backdrop-blur-xl sm:px-8"><div className="mobile-topbar hidden items-center gap-2"><Shield size={19} className="text-[#61d7ff]" /><b>CacheGuard</b></div><div className="hidden text-xs text-[#8997b0] sm:block">Operations <span className="px-2">/</span> Live view</div><div className="ml-auto flex items-center gap-2"><span role="status" className={`hidden text-xs sm:inline ${state === "connected" ? "text-[#9be15d]" : "text-[#ffad9d]"}`}>{statusText}</span><button disabled className="icon-button h-9 w-9 rounded-lg opacity-40" title="Notifications are not available"><Bell size={15} /></button><button aria-label="Open command palette" onClick={() => setShowCommand(true)} className="icon-button h-9 w-9 rounded-lg"><Search size={15} /></button><button onClick={() => void refresh()} disabled={refreshing} className="glass-soft flex h-9 items-center gap-2 px-3 text-xs font-bold text-[#b9ecff] disabled:opacity-50"><RefreshCw size={14} className={refreshing ? "animate-spin" : ""} /><span className="hidden sm:inline">Sync</span></button></div></header>
      <main id="overview" className="mx-auto max-w-[1500px] p-4 sm:p-7 lg:p-9">
        <section className="glass mb-5 flex flex-wrap items-center justify-between gap-5 p-6"><div><p className="eyebrow">CacheGuard · Operations</p><h1 className="display-font mt-3 text-3xl font-semibold tracking-tight text-[#eef8ee]">Security overview</h1><p className="mt-2 max-w-2xl text-sm leading-6 text-[#9aa9a5]">Live request counters, risk scores, and recent login events from the Spring Boot API.</p>{paused && <p className="mt-3 text-xs text-[#ffcf83]">Dashboard polling paused. Backend protection remains active.</p>}</div><div className="flex flex-wrap gap-2"><button onClick={() => setPaused((value) => !value)} className="glass-soft flex h-10 items-center gap-2 px-3 text-xs font-bold">{paused ? <Play size={14} /> : <Pause size={14} />}{paused ? "Resume polling" : "Pause polling"}</button><button onClick={() => setShowSample(true)} className="flex h-10 items-center gap-2 rounded-lg bg-[#61d7ff] px-4 text-xs font-extrabold uppercase tracking-wide text-[#101609] hover:bg-[#a8eaff]"><Zap size={14} />Run sample</button></div></section>
        {state === "disconnected" && <section role="alert" className="mb-5 flex items-start gap-3 rounded-xl border border-[#ff7e62]/30 bg-[#ff7e62]/[.07] p-4 text-sm"><AlertTriangle size={17} className="mt-0.5 shrink-0 text-[#ff9c87]" /><div className="min-w-0"><p className="font-semibold text-[#ffad9d]">Backend unavailable</p><p className="mt-1 break-words text-xs text-[#b9a59f]">{error}</p><button onClick={() => void refresh()} className="mt-3 underline underline-offset-4">Retry</button></div></section>}
        {state === "loading" && <div role="status" className="glass mb-5 p-5 text-sm text-[#9aa9a5]">Connecting to CacheGuard and loading current Redis-backed data…</div>}
        <section id="traffic" aria-label="Request metrics" className="grid gap-3 sm:grid-cols-2 xl:grid-cols-5"><Metric label="Total API requests" value={number(stats?.totalRequests)} note="Since Redis counters were initialized" icon={Network} /><Metric label="Rate-limit blocks" value={number(stats?.rateLimitedCount)} note="HTTP 429 responses" icon={ShieldAlert} /><Metric label="Risk blocks" value={number(stats?.riskBlockedCount)} note="Login attempts blocked by the risk gate" icon={LockKeyhole} /><Metric label="CAPTCHA challenges" value={number(stats?.flaggedCount)} note="Unverified challenge responses" icon={Users} /><Metric label="Risk hotlist users" value={number(stats?.hotlistSize)} note="Current Redis risk hotlist size" icon={LockKeyhole} /></section>
        <section className="mt-5 grid gap-5 xl:grid-cols-[1.25fr_.75fr]"><article className="glass p-5"><div className="flex flex-wrap items-start justify-between gap-3"><div><p className="eyebrow">Traffic shield</p><h2 className="display-font mt-1 text-lg font-bold">Request history</h2></div><span className="status-pill cyan">Unavailable</span></div><p className="mt-5 text-sm leading-6 text-[#8997b0]">The API exposes cumulative counters only. It does not provide time-series data, so a traffic chart and time-range selector are not available.</p></article><article id="redis-topology" className="glass p-5"><div className="flex items-center gap-2"><Database size={16} className="text-[#61d7ff]" /><div><p className="eyebrow">Redis topology</p><h2 className="display-font mt-1 text-lg font-bold">{redisTopology ? `Connected · ${redisTopology.role}` : "Unavailable"}</h2></div></div>{redisTopology ? <div className="mt-5 grid grid-cols-2 gap-3 text-sm">{[["Redis version",redisTopology.version],["Connected clients",redisTopology.connectedClients],["Memory used",redisTopology.usedMemoryHuman],["Database keys",redisTopology.databaseKeys],["Ping latency",`${redisTopology.pingMs} ms`],["Uptime",`${redisTopology.uptimeSeconds}s`],["Connections received",redisTopology.totalConnectionsReceived],["Commands processed",redisTopology.totalCommandsProcessed]].map(([label,value]) => <div key={label} className="rounded-lg bg-white/[.03] p-3"><p className="eyebrow">{label}</p><p className="mt-2 font-semibold">{value}</p></div>)}</div> : <p className="mt-5 text-sm text-[#8997b0]">Live Redis topology data will appear when the backend is connected.</p>}</article></section>
        <section id="hotlist" className="glass mt-5 overflow-hidden"><div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/[.08] px-5 py-4"><div><p className="eyebrow">Risk hotlist · live API</p><h2 className="display-font mt-1 text-lg font-bold">Accounts by risk score</h2></div><button disabled={!stats || hotlist.length === 0} onClick={() => exportHotlist(hotlist)} className="glass-soft flex items-center gap-2 rounded-lg px-3 py-2 text-xs font-semibold disabled:opacity-40"><Download size={14} />Export CSV</button></div><div className="overflow-x-auto"><table className="w-full min-w-[440px] text-left text-sm"><thead className="text-xs text-[#8997b0]"><tr><th className="px-5 py-3">Username</th><th className="px-5 py-3">Risk score</th><th className="px-5 py-3">Risk level</th><th className="px-5 py-3">Details</th></tr></thead><tbody>{hotlist.map((entry) => <tr key={entry.username} className="border-t border-white/[.06]"><td className="px-5 py-3.5 font-medium">{entry.username}</td><td className="px-5 py-3.5 font-mono">{entry.score}</td><td className="px-5 py-3.5 text-xs text-[#8997b0]">{entry.classification}</td><td className="px-5 py-3.5"><a className="text-xs text-[#a8eaff] underline underline-offset-4" href={`${API_BASE}/api/risk/${encodeURIComponent(entry.username)}`} target="_blank" rel="noreferrer">Open risk response</a></td></tr>)}{state === "connected" && hotlist.length === 0 && <tr><td colSpan={4} className="px-5 py-8 text-center text-sm text-[#8997b0]">No users are currently on the risk hotlist.</td></tr>}{state !== "connected" && <tr><td colSpan={4} className="px-5 py-8 text-center text-sm text-[#8997b0]">Live risk data is unavailable.</td></tr>}</tbody></table></div></section>
        <section id="events" className="glass mt-5 overflow-hidden"><div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/[.08] px-5 py-4"><div><p className="eyebrow">Redis Streams · live API</p><h2 className="display-font mt-1 text-lg font-bold">Recent login events</h2><p className="mt-1 text-xs text-[#8997b0]">Events are available for users in the current hotlist.</p></div><button onClick={() => setShowEvents((value) => !value)} className="glass-soft rounded-lg px-3 py-2 text-xs font-semibold">{showEvents ? "Show fewer" : "View events"}</button></div>{showEvents && <div className="divide-y divide-white/[.06]">{eventGroups.flatMap((group) => group.events.map((event, index) => <div key={`${group.username}-${event.timestamp}-${index}`} className="grid gap-1 px-5 py-3 text-xs sm:grid-cols-[1fr_1.4fr_1fr_1fr]"><span className="font-medium">{group.username}</span><time className="text-[#8997b0]">{event.timestamp}</time><span className="text-[#8997b0]">Claimed IP: {event.ip}</span><span className="text-[#8997b0]">Result: {event.result}</span></div>))}{state === "connected" && eventGroups.every((group) => group.events.length === 0) && <p className="px-5 py-6 text-center text-sm text-[#8997b0]">No login events are available for current hotlist accounts.</p>}{state !== "connected" && <p className="px-5 py-6 text-center text-sm text-[#8997b0]">Live login event data is unavailable.</p>}</div>}</section>
        <section className="mt-5 flex flex-wrap items-center justify-between gap-4 rounded-xl border border-white/[.08] bg-white/[.025] px-5 py-4"><div><p className="text-sm font-semibold text-[#dce8dd]">Sample harness</p><p className="mt-1 text-xs text-[#8997b0]">Copy a PowerShell command to run one of the included local scenarios.</p></div><button onClick={() => setShowSample(true)} className="glass-soft flex items-center gap-2 rounded-lg px-3 py-2 text-xs font-bold"><TerminalSquare size={14} />Show commands</button></section>
        <footer className="flex flex-wrap justify-between gap-3 py-6 text-xs text-[#667773]"><span>CacheGuard Console</span><span className="flex items-center gap-2"><Clock3 size={13} />{paused ? "Polling paused" : statusText}</span></footer>
      </main>
    </div>
    {showSample && <RunSampleDialog onClose={() => setShowSample(false)} onRefresh={() => void refresh()} />}
    {showCommand && <CommandPalette onClose={() => setShowCommand(false)} onSample={() => setShowSample(true)} onRefresh={() => void refresh()} />}
  </div>;
}
