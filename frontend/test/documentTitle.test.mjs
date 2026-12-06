import { composeTitle } from '../src/util/documentTitle';

/** The tab title in the main app: "App · Page". */
export default function run() {
  let fail = 0;
  const check = (name, got, want) => {
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (!ok) fail++;
    console.log(ok ? '  ok  ' : '  FAIL', name, ok ? '' : `\n        got:  ${JSON.stringify(got)}\n        want: ${JSON.stringify(want)}`);
  };
  check('app and page', composeTitle('Nibras.pkm', 'Resources'), 'Nibras.pkm · Resources');
  check('no page name', composeTitle('Nibras.pkm', undefined), 'Nibras.pkm');
  check('app name not loaded yet', composeTitle(undefined, 'Kanban'), 'Kanban');
  check('neither', composeTitle(undefined, undefined), undefined);
  return fail;
}
