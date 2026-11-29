import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { MessageChannel } from 'node:worker_threads';
import { test } from 'node:test';
import { JSDOM } from 'jsdom';

const require = createRequire(import.meta.url);
const jquery = readFileSync(require.resolve('jquery'), 'utf8');
const jqGrid = readFileSync(require.resolve('free-jqgrid/js/jquery.jqgrid.src.js'), 'utf8');
const script = readFileSync(new URL('../../main/assets/capture/plan.js', import.meta.url), 'utf8');

const anatomy = { jxzxjhxx_id: '24105', kch: 'MED01', kcmc: '解剖学' };
const histology = { jxzxjhxx_id: '39412', kch: 'MED02', kcmc: '组织学' };

function openPlanPage(t, data, { rememberedId, stableKey = true, pageSize } = {}) {
  const { window } = new JSDOM(`
    <table id="tabGrid"></table>
    <a href="#messages">课程信息</a>
    <div id="messages"><table id="kcxxGrid"></table></div>
  `, { runScripts: 'outside-only' });
  const bridge = new MessageChannel();
  t.after(() => {
    window.close();
    bridge.port1.close();
    bridge.port2.close();
  });
  const reply = new Promise((resolve) => {
    bridge.port2.on('message', (message) => {
      const result = JSON.parse(message);
      if (result.status !== 'progress') resolve(result);
    });
  });

  window.toolkitCapture = bridge.port1;
  window.eval(jquery);
  window.eval(jqGrid);
  if (rememberedId !== undefined) window.__toolkitPlanId = rememberedId;

  const $ = window.jQuery;
  const plans = $('#tabGrid').jqGrid({
    datatype: 'local',
    colModel: [
      ...(stableKey ? [{ name: 'jxzxjhxx_id', key: true, hidden: true }] : []),
      { name: 'kch' }, { name: 'kcmc' },
    ],
    idPrefix: 'plan_',
    multiselect: true,
  });
  data.forEach((plan, index) => plans.jqGrid('addRowData', `plan_${index + 1}`, plan));
  if (pageSize) plans.jqGrid('setGridParam', { rowNum: pageSize }).trigger('reloadGrid');
  const courseTab = window.document.querySelector('a[href="#messages"]');
  const coursePanel = window.document.getElementById('messages');
  const selectedRows = () => plans.jqGrid('getGridParam', 'selarrrow');
  courseTab.addEventListener('click', (event) => {
    event.preventDefault();
    if (selectedRows().length !== 1) return;
    const { kch, kcmc } = plans.jqGrid('getLocalRow', selectedRows()[0]);
    $('#kcxxGrid').jqGrid({
      datatype: 'local',
      data: [{ kch, kcmc }],
      colModel: [{ name: 'kch', key: true }, { name: 'kcmc' }],
    });
    coursePanel.classList.add('active');
  });

  window.eval(script);
  return {
    reply,
    selectedRows,
    plans,
    selectPlan(rowNumber) {
      window.document.getElementById(`plan_${rowNumber}`).querySelector('input[type=checkbox]').click();
      courseTab.click();
    },
  };
}

test('前台实际选择的培养方案可以在后台从重排后的列表找到', { timeout: 8000 }, async (t) => {
  const foreground = openPlanPage(t, [anatomy, histology]);
  foreground.selectPlan(2);
  const selected = await foreground.reply;
  assert.equal(selected.status, 'ok');
  assert.equal(selected.onlyPlan, false);
  assert.equal(selected.planId, histology.jxzxjhxx_id);
  assert.equal(selected.courses[0].kch, histology.kch);

  const background = openPlanPage(t, [histology, anatomy], { rememberedId: selected.planId });
  const repeated = await background.reply;
  assert.equal(repeated.status, 'ok');
  assert.equal(repeated.onlyPlan, false);
  assert.equal(repeated.planId, selected.planId);
  assert.equal(repeated.courses[0].kch, histology.kch);
});

test('学校仅返回一个培养方案时，旧标识失效也能采集并保存当前业务主键', { timeout: 8000 }, async (t) => {
  const background = openPlanPage(t, [anatomy], { rememberedId: '7' });
  const result = await background.reply;
  assert.equal(result.status, 'ok');
  assert.equal(result.onlyPlan, true);
  assert.equal(result.planId, anatomy.jxzxjhxx_id);
  assert.equal(result.courses[0].kch, anatomy.kch);
});

test('学校返回多个培养方案且旧标识失效时，请求选择并保持未选中状态', { timeout: 8000 }, async (t) => {
  const background = openPlanPage(t, [anatomy, histology], { rememberedId: '1', pageSize: 1 });
  assert.equal(background.plans.jqGrid('getGridParam', 'records'), 2);
  assert.equal(background.plans.jqGrid('getGridParam', 'lastpage'), 2);
  assert.equal(background.plans.find('tr.jqgrow').length, 1);
  assert.equal((await background.reply).status, 'action');
  assert.equal(background.selectedRows().length, 0);
});

test('没有业务主键时可采集单一方案，结果中的方案标识为空', { timeout: 8000 }, async (t) => {
  const page = openPlanPage(t, [anatomy], { stableKey: false });
  const result = await page.reply;
  assert.equal(result.status, 'ok');
  assert.equal(result.onlyPlan, true);
  assert.equal(result.planId, null);
  assert.equal(result.courses[0].kch, anatomy.kch);
});
