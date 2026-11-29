(function () {
  if (window.__zfjwCaptureTimer) clearInterval(window.__zfjwCaptureTimer);
  const runId = (window.__zfjwCaptureRunId || 0) + 1;
  window.__zfjwCaptureRunId = runId;
  let attempts = 0;
  let requested = false;
  let sourceRows = null;

  function finish(payload) {
    clearInterval(timer);
    if (window.__zfjwCaptureRunId === runId) window.toolkitCapture.postMessage(JSON.stringify(payload));
  }

  function clean(value) {
    return String(value ?? '').replace(/[\p{Cf}\p{Zs}]/gu, '').trim();
  }

  function completeRows($, grid, response) {
    const type = grid.jqGrid('getGridParam', 'datatype');
    const reader = grid.jqGrid('getGridParam', type === 'local' ? 'localReader' : 'jsonReader');
    const read = field => $.jgrid.getAccessor(response, reader[field]);
    const records = String(read('records')).trim();
    const pages = String(read('total')).trim();
    const rows = read('root');
    if (!/^\d+$/.test(records) || pages !== '1' || !Array.isArray(rows) || !rows.length || rows.length !== Number(records)) return null;
    return rows;
  }

  const timer = window.__zfjwCaptureTimer = setInterval(() => {
    if (++attempts > 100) {
      finish({status: 'error', message: '等待完整成绩超时，请重新采集'});
      return;
    }
    const $ = window.jQuery;
    const table = document.getElementById('tabGrid');
    if (!$?.fn?.jqGrid || !table?.p || !table.grid?.hDiv || table.grid.hDiv.loading) return;
    const grid = $(table);
    if (!requested) {
      const year = document.getElementById('xnm');
      const term = document.getElementById('xqm');
      const search = document.getElementById('search_go');
      requested = true;
      for (const select of [year, term, document.getElementById('kcbjdm_cx')]) {
        if (select) {
          select.value = '';
          $(select).trigger('chosen:updated');
        }
      }
      grid.one('jqGridLoadComplete.zfjwCapture', (_, response) => {
        sourceRows = completeRows($, grid, response);
        if (!sourceRows) finish({status: 'error', message: '学校未返回完整成绩'});
      });
      grid.jqGrid('setGridParam', {rowNum: 10000, page: 1});
      if (search) search.click();
      else grid.jqGrid('setGridParam', {postData: {xnm: '', xqm: '', kcbjdm_cx: ''}}).trigger('reloadGrid');
      return;
    }
    if (!sourceRows) return;
    if (sourceRows.every(row =>
      row && (clean(row.kch) || clean(row.kcmc)) && row.sfxwkc != null && row.bfzcj != null)) {
      const rows = sourceRows.map(row => Object.fromEntries(Object.entries(row).map(([key, value]) => [key, clean(value)])));
      finish({status: 'ok', path: 'data', rows});
      return;
    }
    const rows = Array.from(table.querySelectorAll('tr.jqgrow'), tr =>
      Object.fromEntries(Array.from(tr.querySelectorAll('td[aria-describedby^="tabGrid_"]'), cell =>
        [cell.getAttribute('aria-describedby').slice('tabGrid_'.length), clean(cell.textContent)])));
    if (rows.length === sourceRows.length && rows.every(row => row.kch || row.kcmc)) {
      finish({status: 'ok', path: 'dom', rows});
    } else {
      finish({status: 'error', message: '成绩记录缺少课程信息或总数不符'});
    }
  }, 300);
})();
