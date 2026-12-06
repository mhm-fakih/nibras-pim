import { linksOf } from '../src/util/pastedLinks';

/** Resources → "from a URL": the links in a pasted block, one per line. */
export default function run() {
  let fail = 0;
  const check = (name, got, want) => {
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (!ok) fail++;
    console.log(ok ? '  ok  ' : '  FAIL', name, ok ? '' : `\n        got:  ${JSON.stringify(got)}\n        want: ${JSON.stringify(want)}`);
  };
  check('one link', linksOf('https://a.org/x'), ['https://a.org/x']);
  check('several, trimmed, CRLF, blank lines', linksOf(' https://a.org \r\n\r\nhttp://b.net/p?q=1\n'), ['https://a.org', 'http://b.net/p?q=1']);
  check('repeats kept once, order kept', linksOf('https://b\nhttps://a\nhttps://b'), ['https://b', 'https://a']);
  check('words and non-web lines ignored', linksOf('my list:\nftp://x\nhttps://a.org see this\nhttps://c.org'), ['https://c.org']);
  check('nothing', linksOf(''), []);
  check('Arabic path kept', linksOf('https://ar.wikipedia.org/wiki/قرآن'), ['https://ar.wikipedia.org/wiki/قرآن']);
  return fail;
}
