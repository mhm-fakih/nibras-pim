/**
 * Side-by-side layout for a day's timed events: events that overlap (directly or through a chain)
 * form a cluster sharing the column's width; each takes the first lane free at its start.
 * Times are minutes from midnight; `end` should already include any minimum drawn length.
 */
export function laneLayout<K>(items: { key: K; start: number; end: number }[]): Map<K, { lane: number; lanes: number }> {
  const sorted = [...items].sort((a, b) => a.start - b.start || b.end - a.end);
  const out = new Map<K, { lane: number; lanes: number }>();
  let cluster: { key: K; lane: number }[] = [];
  let laneEnds: number[] = [];
  let clusterEnd = -Infinity;
  const flush = () => {
    for (const c of cluster) out.set(c.key, { lane: c.lane, lanes: laneEnds.length });
    cluster = [];
    laneEnds = [];
  };
  for (const it of sorted) {
    if (it.start >= clusterEnd) flush();
    let lane = laneEnds.findIndex((e) => e <= it.start);
    if (lane === -1) {
      lane = laneEnds.length;
      laneEnds.push(it.end);
    } else {
      laneEnds[lane] = it.end;
    }
    cluster.push({ key: it.key, lane });
    clusterEnd = Math.max(clusterEnd === -Infinity ? it.end : clusterEnd, it.end);
  }
  flush();
  return out;
}

/** The hours the grid shows: the chosen From–To, widened to take in every timed event. */
export function visibleHours(
  fromHour: number,
  toHour: number,
  events: { startMin: number; endMin: number }[],
): { start: number; end: number } {
  let start = fromHour;
  let end = toHour;
  for (const e of events) {
    start = Math.min(start, Math.floor(e.startMin / 60));
    end = Math.max(end, Math.min(24, Math.ceil(e.endMin / 60)));
  }
  return { start, end };
}
