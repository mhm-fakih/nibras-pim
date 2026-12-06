/** The web links in pasted text, one per line, in order, each once. Other lines are ignored. */
export function linksOf(text: string): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!/^https?:\/\/\S+$/i.test(line) || seen.has(line)) continue;
    seen.add(line);
    out.push(line);
  }
  return out;
}
