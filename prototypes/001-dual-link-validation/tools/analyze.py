#!/usr/bin/env python3
"""Session report for the dual-link validation (specs/001-dual-link-validation).

Reads one JSONL event log copied from the watch (contracts/event-log.md) and prints a
Markdown report (contracts/session-report.md). Standard library only. It only reads the
file: no network, no device access (FR-021).

Usage:
    python3 tools/analyze.py <file.jsonl> [--ios-sent N --ios-start <ISO 8601> --ios-interval <min>]
                             [--android-sent N [--android-received N]] [--out <report.md>]

Exit codes: 0 report generated; 1 unreadable file or no session_start.
"""
from __future__ import annotations

import argparse
import json
import sys
from collections import Counter, defaultdict
from datetime import datetime, timedelta, timezone

GAP_REPORT_S = 180          # gap between heartbeats shown in the report
GAP_DISQUALIFY_S = 5 * 60   # gap that disqualifies SC-001
SC001_MIN_S = 8 * 3600
SC004_LIMIT_S = 120
SC004_MIN_TRIALS = 5
SC005_MIN = 0.95
FLAG_PRE_EXISTING = 1 << 2
PROBE_APP_ID = "dev.crossbeat.probe"


# --------------------------------------------------------------------------- reading

def read_events(path: str) -> tuple[list[dict], int]:
    """Returns events sorted by (boot, up) and the number of unreadable lines skipped."""
    events, skipped = [], 0
    try:
        with open(path, encoding="utf-8") as f:
            for index, line in enumerate(f):
                line = line.strip()
                if not line:
                    continue
                try:
                    obj = json.loads(line)
                except json.JSONDecodeError:
                    skipped += 1  # incomplete line from a process killed mid-write
                    continue
                if not isinstance(obj, dict) or "type" not in obj or "ts" not in obj:
                    skipped += 1
                    continue
                obj["_i"] = index
                events.append(obj)
    except (OSError, UnicodeDecodeError) as exc:
        raise SystemExit(f"error: cannot read {path}: {exc}") from None
    # Contract order: boot, then uptime. Without a boot counter (-1 when the setting is
    # missing), uptime restarts at each reboot, so the append order of the file is used.
    if events and all(isinstance(e.get("boot"), int) and e["boot"] >= 0 for e in events):
        events.sort(key=lambda e: (e["boot"], e.get("up", 0), e["_i"]))
    return events, skipped


# --------------------------------------------------------------------------- formatting

def fmt_time(ts_ms: float) -> str:
    return datetime.fromtimestamp(ts_ms / 1000).strftime("%Y-%m-%d %H:%M:%S")


def fmt_clock(ts_ms: float) -> str:
    return datetime.fromtimestamp(ts_ms / 1000).strftime("%H:%M:%S")


def fmt_dur(seconds: float | None) -> str:
    if seconds is None:
        return "—"
    seconds = int(round(seconds))
    h, rem = divmod(seconds, 3600)
    m, s = divmod(rem, 60)
    if h:
        return f"{h}h{m:02d}m{s:02d}s"
    if m:
        return f"{m}m{s:02d}s"
    return f"{s}s"


def pct(num: int, den: int) -> str:
    return f"{100 * num / den:.1f}%" if den else "—"


def verdict(ok: bool | None) -> str:
    return {True: "atingido", False: "não atingido", None: "não se aplica"}[ok]


def table(headers: list[str], rows: list[list]) -> list[str]:
    out = ["| " + " | ".join(headers) + " |", "|" + "---|" * len(headers)]
    out += ["| " + " | ".join(str(c) for c in row) + " |" for row in rows]
    return out


# --------------------------------------------------------------------------- analysis

class Analysis:
    def __init__(self, events: list[dict], args: argparse.Namespace):
        self.events = events
        self.args = args
        starts = [e for e in events if e["type"] == "session_start"]
        if not starts:
            raise ValueError("no session_start")
        self.start = starts[0]
        ends = [e for e in events if e["type"] == "session_end"]
        self.end_event = ends[-1] if ends else None
        self.t0 = self.start["ts"]
        self.t1 = self.end_event["ts"] if self.end_event else events[-1]["ts"]
        self.duration_s = (self.t1 - self.t0) / 1000
        self._link()

    # ---- link with the iPhone (data-model.md → Evento de link)
    def _link(self) -> None:
        self.ready_intervals: list[tuple[float, float]] = []
        self.drops: list[dict] = []          # link_down from ready (or reboot while ready)
        self.user_stops = 0
        self.ancs_session_of: dict[int, int] = {}  # event index -> ANCS session number
        ready_since = None
        last_ts = self.t0
        ancs_session = 0
        for i, e in enumerate(self.events):
            t = e["type"]
            if t == "link_ready":
                if ready_since is None:
                    ready_since = e["ts"]
                ancs_session += 1
            elif t == "link_down" and e.get("from") == "ready":
                if ready_since is not None:
                    self.ready_intervals.append((ready_since, e["ts"]))
                    ready_since = None
                if e.get("reason") == "user-stop":
                    self.user_stops += 1
                else:
                    self.drops.append({"ts": e["ts"], "reason": e.get("reason") or "—", "i": i})
            elif t == "boot" and ready_since is not None:
                # The process died with the link ready: no link_down was written.
                self.ready_intervals.append((ready_since, last_ts))
                ready_since = None
                self.drops.append({"ts": last_ts, "reason": "watch-reboot", "i": i})
            elif t == "bond_lost" and ready_since is not None:
                self.ready_intervals.append((ready_since, e["ts"]))
                ready_since = None
                self.drops.append({"ts": e["ts"], "reason": "bond-lost", "i": i})
            self.ancs_session_of[i] = ancs_session
            last_ts = e["ts"]
        if ready_since is not None:
            self.ready_intervals.append((ready_since, self.t1))
        for d in self.drops:
            nxt = next((e for e in self.events[d["i"] + 1:] if e["type"] == "link_ready"), None)
            d["back_s"] = (nxt["ts"] - d["ts"]) / 1000 if nxt else None

    def ready_at(self, ts: float) -> bool:
        return any(a <= ts <= b for a, b in self.ready_intervals)

    # ---- sections
    def section_session(self) -> list[str]:
        s = self.start
        rows = [
            ["Identificador", s.get("sessionId", "—")],
            ["Tipo", s.get("kind", "—")],
            ["Forma", s.get("topology", "—")],
            ["Estratégia", s.get("strategy", "—")],
            ["Papel do app do iPhone", s.get("iosAppRole", "—")],
            ["Estado do app do iPhone", s.get("iosAppState", "—")],
            ["Início", fmt_time(self.t0)],
            ["Fim", fmt_time(self.t1) + ("" if self.end_event else " (sessão sem `session_end`: último evento)")],
            ["Duração", fmt_dur(self.duration_s)],
        ]
        return ["## Sessão", ""] + table(["Campo", "Valor"], rows)

    def section_coverage(self, skipped: int) -> tuple[list[str], bool | None]:
        points = [("start", self.t0)]
        for e in self.events:
            if e["type"] == "heartbeat" and self.t0 <= e["ts"] <= self.t1:
                points.append(("hb", e["ts"]))
        points.append(("end", self.t1))
        boots = [e["ts"] for e in self.events if e["type"] == "boot"]
        gaps, reboot_gaps = [], []
        for (_, a), (_, b) in zip(points, points[1:]):
            gap = (b - a) / 1000
            if gap <= GAP_REPORT_S:
                continue
            if any(a <= t <= b for t in boots):
                reboot_gaps.append((a, b, gap))
            else:
                gaps.append((a, b, gap))
        worst = max((g for _, _, g in gaps), default=0)
        disqualified = any(g > GAP_DISQUALIFY_S for _, _, g in gaps)
        long_enough = self.duration_s >= SC001_MIN_S
        sc001 = (long_enough and not disqualified) if self.start.get("kind") == "endurance" else None
        out = ["## Cobertura do registro", ""]
        out += table(["Medida", "Valor"], [
            ["Batimentos", sum(1 for k, _ in points if k == "hb")],
            [f"Lacunas acima de {GAP_REPORT_S} s", len(gaps)],
            ["Maior lacuna", fmt_dur(worst) if gaps else "—"],
            ["Lacunas acima de 5 min", sum(1 for _, _, g in gaps if g > GAP_DISQUALIFY_S)],
            ["Reinícios do relógio (`boot`)", len(boots)],
            ["Linhas ilegíveis ignoradas", skipped],
            ["SC-001 (8 h ou mais e nenhuma lacuna acima de 5 min)",
             f"{verdict(sc001)}" + ("" if sc001 is not None else " (só sessões `endurance`)")
             + ("" if long_enough else f"; duração {fmt_dur(self.duration_s)}")],
        ])
        if gaps:
            out += ["", "Lacunas:", ""]
            out += table(["De", "Até", "Duração"], [[fmt_clock(a), fmt_clock(b), fmt_dur(g)] for a, b, g in gaps])
        if reboot_gaps:
            out += ["", "Intervalos com reinício (não desqualificam):", ""]
            out += table(["De", "Até", "Duração"], [[fmt_clock(a), fmt_clock(b), fmt_dur(g)] for a, b, g in reboot_gaps])
        return out, sc001

    def section_link(self) -> list[str]:
        ready_s = sum((b - a) / 1000 for a, b in self.ready_intervals)
        first_ready = next((e["ts"] for e in self.events if e["type"] == "link_ready"), None)
        out = ["## Link com o iPhone", ""]
        out += table(["Medida", "Valor"], [
            ["Tempo total em `ready`", fmt_dur(ready_s)],
            ["Percentual da sessão em `ready`", pct(ready_s, self.duration_s) if self.duration_s else "—"],
            ["Primeiro `link_ready`", fmt_clock(first_ready) if first_ready else "nunca"],
            ["Quedas (saída de `ready`)", len(self.drops)],
            ["Encerramentos pelo desenvolvedor", self.user_stops],
            ["`pairing_failed`", sum(1 for e in self.events if e["type"] == "pairing_failed")],
            ["`bond_lost`", sum(1 for e in self.events if e["type"] == "bond_lost")],
        ])
        return out

    def section_reconnections(self) -> list[str]:
        out = ["## Reconexões", ""]
        if not self.drops:
            return out + ["Nenhuma queda."]
        rows = [[fmt_clock(d["ts"]), d["reason"], fmt_dur(d["back_s"]) if d["back_s"] is not None else "não voltou"]
                for d in self.drops]
        out += table(["Hora", "Motivo", "Tempo até `ready`"], rows)
        out += ["", "O tempo inclui o período em que a causa ainda estava presente. A SC-004 usa a seção seguinte."]
        return out

    def section_interruptions(self) -> tuple[list[str], dict[str, bool]]:
        trials: dict[tuple[str, int], dict] = {}
        for i, e in enumerate(self.events):
            if e["type"] != "marker" or not e.get("kind") or not e.get("trial"):
                continue
            key = (e["kind"], int(e["trial"]))
            if e.get("phase") == "start":
                trials.setdefault(key, {"start": e["ts"], "start_i": i})
            elif e.get("phase") == "restored" and key in trials and "restored" not in trials[key]:
                trials[key]["restored"] = e["ts"]
                trials[key]["restored_i"] = i
        for (kind, _), tr in trials.items():
            if kind == "watch-reboot" and "restored" not in tr:
                boot = next(((j, e) for j, e in enumerate(self.events) if j > tr["start_i"] and e["type"] == "boot"), None)
                if boot:
                    tr["restored"], tr["restored_i"] = boot[1]["ts"], boot[0]
        by_kind: dict[str, list] = defaultdict(list)
        for (kind, trial), tr in sorted(trials.items()):
            if "restored" not in tr:
                by_kind[kind].append((trial, "sem marcação de fim", None, None))
                continue
            dropped = any(tr["start_i"] <= d["i"] <= tr["restored_i"] for d in self.drops)
            if not dropped:
                # The link went down during this window only if a drop is recorded in it.
                by_kind[kind].append((trial, "não conta: o link não caiu", None, None))
                continue
            nxt = next((e for e in self.events[tr["restored_i"]:] if e["type"] == "link_ready"), None)
            rec = (nxt["ts"] - tr["restored"]) / 1000 if nxt else None
            if rec is not None and rec < 0:
                rec = 0.0
            passed = rec is not None and rec <= SC004_LIMIT_S
            by_kind[kind].append((trial, "conta", rec, passed))
        out = ["## Interrupções provocadas", ""]
        if not by_kind:
            return out + ["Nenhuma marcação de interrupção."], {}
        summary, detail, sc004 = [], [], {}
        for kind, rows in by_kind.items():
            counted = [r for r in rows if r[1] == "conta"]
            ok = [r for r in counted if r[3]]
            worst = max((r[2] for r in counted if r[2] is not None), default=None)
            not_back = any(r[2] is None for r in counted)
            sc = len(counted) >= SC004_MIN_TRIALS and len(ok) == len(counted)
            sc004[kind] = sc
            summary.append([kind, len(counted), f"{len(ok)} de {len(counted)}",
                            "não voltou" if not_back else fmt_dur(worst), verdict(sc)])
            for trial, status, rec, passed in rows:
                detail.append([kind, trial, status, fmt_dur(rec) if rec is not None else ("não voltou" if status == "conta" else "—"),
                               {True: "sim", False: "não", None: "—"}[passed]])
        out += table(["Tipo", "Tentativas que contam", f"Voltaram em até {SC004_LIMIT_S} s", "Pior tempo", "SC-004"], summary)
        out += ["", f"A SC-004 exige ao menos {SC004_MIN_TRIALS} tentativas que contam por tipo, todas de volta em até {SC004_LIMIT_S} s.", ""]
        out += table(["Tipo", "Tentativa", "Situação", "Tempo desde a marcação de fim", "Passou"], detail)
        return out, sc004

    def section_ios(self) -> tuple[list[str], bool | None]:
        added_flags: dict[tuple[int, int], int] = {}
        added_ts: dict[tuple[int, int], float] = {}
        by_event = Counter()
        attrs_failed = 0
        seen: dict[int, dict] = {}
        for i, e in enumerate(self.events):
            t = e["type"]
            sess = self.ancs_session_of.get(i, 0)
            if t == "ancs_event":
                by_event[e.get("event", "?")] += 1
                if e.get("event") == "added":
                    added_flags[(sess, e.get("uid"))] = int(e.get("flags", 0))
                    added_ts[(sess, e.get("uid"))] = e["ts"]
            elif t == "ancs_attrs_failed":
                attrs_failed += 1
            elif t == "ancs_attrs" and e.get("testSeq") is not None and e.get("appId", PROBE_APP_ID) == PROBE_APP_ID:
                seq = int(e["testSeq"])
                flags = added_flags.get((sess, e.get("uid")), 0)
                live = not (flags & FLAG_PRE_EXISTING)
                ts = added_ts.get((sess, e.get("uid")), e["ts"])
                prev = seen.get(seq)
                if prev is None or (live and not prev["live"]):
                    seen[seq] = {"live": live, "ts": ts}
        args = self.args
        sent = args.ios_sent if args.ios_sent is not None else max(seen, default=0)
        seqs = list(range(1, sent + 1))
        timed = args.ios_start is not None and args.ios_interval is not None
        if timed:
            start = parse_iso(args.ios_start)
            gen = {k: (start + timedelta(minutes=args.ios_interval * (k - 1))).timestamp() * 1000 for k in seqs}
            gen = {k: t for k, t in gen.items() if t <= self.t1}
            active = [k for k in gen if self.ready_at(gen[k])]
            during = [k for k in gen if k not in active]
        else:
            gen, active, during = {}, seqs, []
        live_active = [k for k in active if k in seen and seen[k]["live"]]
        recovered = [k for k in seqs if k in seen and not seen[k]["live"]]
        never = [k for k in seqs if k not in seen]
        sc005 = (len(live_active) / len(active) >= SC005_MIN) if active else None
        out = ["## Notificações do iPhone", ""]
        rows = [
            ["Notificações `CB-IOS` consideradas", sent],
            ["Geradas com o link ativo" if timed else "Denominador (todas as enviadas)", len(active)],
            ["Entregues ao vivo, entre as geradas com o link ativo", f"{len(live_active)} de {len(active)} ({pct(len(live_active), len(active))})"],
            ["Recuperadas na reconexão (só com a marca de pré-existente)", len(recovered)],
            ["Nunca vistas", len(never)],
        ]
        if timed:
            rec_during = [k for k in during if k in seen]
            rows.append(["Geradas durante uma queda", len(during)])
            rows.append(["… das quais o relógio viu (ao vivo ou recuperadas)", len(rec_during)])
            delays = [(seen[k]["ts"] - gen[k]) / 1000 for k in live_active if k in gen]
            if delays:
                delays.sort()
                rows.append(["Atraso entre geração e registro (mediana / máximo)",
                             f"{fmt_dur(delays[len(delays) // 2])} / {fmt_dur(delays[-1])}"])
        rows.append([f"SC-005 (≥ {int(SC005_MIN * 100)}% entregues ao vivo)", verdict(sc005)])
        out += table(["Medida", "Valor"], rows)
        if not timed:
            out += ["", "> Sem `--ios-start` e `--ios-interval`, as notificações geradas durante uma queda não são separadas: "
                        "o percentual da SC-005 usa todas as enviadas como denominador."]
        if never:
            out += ["", "Sequências nunca vistas: " + ", ".join(f"#{k:04d}" for k in never)]
        if recovered:
            out += ["", "Sequências recuperadas na reconexão: " + ", ".join(f"#{k:04d}" for k in recovered)]
        out += ["", "Eventos do Notification Source por tipo:", ""]
        out += table(["Evento", "Quantidade"], [[k, v] for k, v in sorted(by_event.items())] or [["—", 0]])
        out += ["", f"Falhas ao ler atributos (`ancs_attrs_failed`): {attrs_failed}"]
        return out, sc005

    def section_android_notifications(self) -> tuple[list[str], bool | None]:
        got = {int(e["testSeq"]) for e in self.events if e["type"] == "android_notification" and e.get("testSeq") is not None}
        sent = self.args.android_sent if self.args.android_sent is not None else max(got, default=0)
        out = ["## Notificações do Android", ""]
        if self.args.android_received is not None:
            # Counted in the Galaxy Watch panel by tools/count-mirrored.sh (research.md R11).
            n = self.args.android_received
            sc003 = (n >= sent) if sent else None
            out += table(["Medida", "Valor"], [
                ["`CB-AND` no painel do relógio sobre enviadas", f"{n} de {sent} ({pct(min(n, sent), sent)})"],
                ["Origem da contagem", "painel do relógio (`tools/count-mirrored.sh`); não identifica quais faltaram"],
                ["SC-003 (100% recebidas)", verdict(sc003)],
            ])
            return out, sc003
        received = [k for k in range(1, sent + 1) if k in got]
        missing = [k for k in range(1, sent + 1) if k not in got]
        sc003 = (len(received) == sent) if sent else None
        out += table(["Medida", "Valor"], [
            ["`CB-AND` recebidas sobre enviadas", f"{len(received)} de {sent} ({pct(len(received), sent)})"],
            ["Sequências faltantes", ", ".join(f"#{k:04d}" for k in missing) or "nenhuma"],
            ["SC-003 (100% recebidas)", verdict(sc003)],
        ])
        if self.args.android_sent is None:
            out += ["", "> Sem `--android-sent`, o total enviado é o maior `testSeq` recebido."]
        return out, sc003

    def section_android_link(self) -> list[str]:
        evs = [e for e in self.events if e["type"] == "companion_link"]
        downs = [e for e in evs if e.get("state") == "disconnected"]
        out = ["## Link com o Android", ""]
        out += [f"Desconexões registradas (`companion_link: disconnected`): {len(downs)}", ""]
        if evs:
            out += table(["Hora", "Estado", "Link com o iPhone em `ready`"],
                         [[fmt_clock(e["ts"]), e.get("state"), "sim" if self.ready_at(e["ts"]) else "não"] for e in evs])
        else:
            out += ["Nenhum evento `companion_link`. Se o Android desconectou, isso precisa vir das verificações manuais."]
        out += ["", "A SC-002 depende da classificação de cada desconexão na ficha (atribuível ou não ao link)."]
        return out

    def section_battery(self) -> list[str]:
        hbs = [e for e in self.events if e["type"] == "heartbeat" and self.t0 <= e["ts"] <= self.t1]
        out = ["## Bateria", ""]
        if not hbs:
            return out + ["Sem batimentos."]
        charging_s = power_s = 0.0
        for a, b in zip(hbs, hbs[1:]):
            dt = min((b["ts"] - a["ts"]) / 1000, GAP_REPORT_S)
            charging_s += dt if a.get("charging") else 0
            power_s += dt if a.get("powerSave") else 0
        out += table(["Medida", "Valor"], [
            ["Bateria no início", f"{hbs[0].get('battery', '—')}%"],
            ["Bateria no fim", f"{hbs[-1].get('battery', '—')}%"],
            ["Tempo em carga (aprox.)", fmt_dur(charging_s)],
            ["Tempo em economia de bateria (aprox.)", fmt_dur(power_s)],
        ])
        return out


def parse_iso(value: str) -> datetime:
    dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    if dt.tzinfo is None:
        dt = dt.astimezone()  # naive: Mac local time
    return dt.astimezone(timezone.utc)


def build_report(analysis: Analysis, skipped: int, path: str) -> str:
    lines = [f"# Relatório da sessão `{analysis.start.get('sessionId', '?')}`", "",
             f"Gerado por `tools/analyze.py` a partir de `{path.split('/')[-1]}`. Não editar à mão.", ""]
    lines += analysis.section_session() + [""]
    cov, sc001 = analysis.section_coverage(skipped)
    lines += cov + [""]
    lines += analysis.section_link() + [""]
    lines += analysis.section_reconnections() + [""]
    intr, sc004 = analysis.section_interruptions()
    lines += intr + [""]
    ios, sc005 = analysis.section_ios()
    lines += ios + [""]
    andr, sc003 = analysis.section_android_notifications()
    lines += andr + [""]
    lines += analysis.section_android_link() + [""]
    lines += analysis.section_battery() + [""]
    lines += ["## Critérios", ""]
    lines += table(["Critério", "Resultado"], [
        ["SC-001", verdict(sc001)],
        ["SC-002", "classificar na ficha"],
        ["SC-003", verdict(sc003)],
        ["SC-004", ", ".join(f"{k}: {verdict(v)}" for k, v in sc004.items()) or "sem interrupções"],
        ["SC-005", verdict(sc005)],
    ])
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description="Session report for the dual-link validation.")
    p.add_argument("file", help="JSONL log of one session, copied from the watch")
    p.add_argument("--ios-sent", type=int, help="number of CB-IOS notifications scheduled")
    p.add_argument("--ios-start", help="time of the first CB-IOS notification (ISO 8601)")
    p.add_argument("--ios-interval", type=float, help="minutes between CB-IOS notifications")
    p.add_argument("--android-sent", type=int, help="number of CB-AND notifications sent")
    p.add_argument("--android-received", type=int,
                   help="CB-AND notifications counted in the watch panel by tools/count-mirrored.sh")
    p.add_argument("--out", help="write the Markdown report here instead of stdout")
    args = p.parse_args(argv)
    try:
        events, skipped = read_events(args.file)
    except SystemExit as exc:
        print(exc, file=sys.stderr)
        return 1
    try:
        analysis = Analysis(events, args)
    except ValueError:
        print(f"error: {args.file} has no session_start", file=sys.stderr)
        return 1
    report = build_report(analysis, skipped, args.file)
    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            f.write(report)
    else:
        sys.stdout.write(report)
    return 0


if __name__ == "__main__":
    sys.exit(main())
