import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { MessageChannel } from 'node:worker_threads';
import { test } from 'node:test';
import { JSDOM } from 'jsdom';

const require = createRequire(import.meta.url);
const jquery = readFileSync(require.resolve('jquery'), 'utf8');
const jqGrid = readFileSync(require.resolve('free-jqgrid/js/jquery.jqgrid.src.js'), 'utf8');
const grade = { kch: 'C1', kcmc: '系统解剖学', bfzcj: '90', sfxwkc: '是' };
const examColumns = ['kch', 'kcmc', 'kssj', 'cdmc', 'cdxqmc', 'ksmc', 'ksbz', 'ksfs'];

function capture(t, kind, response) {
  const { window } = new JSDOM(`<table id="tabGrid"></table>
    <select id="cx_xnm"><option value="2026">2026-2027</option></select>
    <select id="cx_xqm"><option value="3">一</option></select>
    <button id="search_go">查询</button>`, { runScripts: 'outside-only' });
  window.eval(jquery);
  window.eval(jqGrid);
  const columns = kind === 'grades' ? Object.keys(grade) : examColumns;
  const table = window.jQuery('#tabGrid').jqGrid({
    datatype: 'local',
    data: [grade],
    colModel: columns.map(name => ({ name })),
    jsonReader: { root: 'items', records: 'totalCount', total: 'totalPage', repeatitems: false },
  });
  window.document.getElementById('search_go').addEventListener('click', () => {
    if (response) table.jqGrid('setGridParam', { datatype: 'jsonstring', datastr: JSON.stringify(response) });
    table.trigger('reloadGrid');
  });
  const bridge = new MessageChannel();
  t.after(() => {
    window.close();
    bridge.port1.close();
    bridge.port2.close();
  });
  window.toolkitCapture = bridge.port1;
  const reply = new Promise(resolve => bridge.port2.once('message', message => resolve(JSON.parse(message))));
  const script = readFileSync(new URL(`../../main/assets/capture/${kind}.js`, import.meta.url), 'utf8');
  window.eval(script);
  return reply;
}

test('完整成绩可从本地表格及学校分页字段读取', { timeout: 8000 }, async t => {
  for (const page of [null, { items: [grade], totalCount: 1, totalPage: 1 }]) {
    const result = await capture(t, 'grades', page);
    assert.equal(result.status, 'ok');
    assert.equal(result.rows[0].kch, grade.kch);
  }
});

test('成绩查询拒绝遗漏行及缺少课程标识的记录', { timeout: 8000 }, async t => {
  for (const page of [
    { items: [grade], totalCount: 2, totalPage: 1 },
    { items: [grade, { bfzcj: '80' }], totalCount: 2, totalPage: 1 },
  ]) {
    assert.equal((await capture(t, 'grades', page)).status, 'error');
  }
});

test('空考表需要本次查询明确返回零条记录', { timeout: 8000 }, async t => {
  assert.equal((await capture(t, 'exams', { items: [], totalCount: null, totalPage: 0 })).status, 'error');
  const result = await capture(t, 'exams', { items: [], totalCount: '0', totalPage: 0 });
  assert.equal(result.status, 'ok');
  assert.deepEqual(result.rows, []);
});
