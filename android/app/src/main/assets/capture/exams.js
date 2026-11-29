(function () {
  if (window.__toolkitExamTimer) clearInterval(window.__toolkitExamTimer);
  let attempts = 0;
  let expected = null;
  let requested = false;
  const send = payload => window.toolkitCapture.postMessage(JSON.stringify(payload));
  const columns = ['kch', 'kcmc', 'kssj', 'cdmc', 'cdxqmc', 'ksmc', 'ksbz', 'ksfs'];
  const timer = window.__toolkitExamTimer = setInterval(() => {
    attempts++;
    const $ = window.jQuery;
    const table = document.getElementById('tabGrid');
    const year = document.getElementById('cx_xnm');
    const term = document.getElementById('cx_xqm');
    const query = document.getElementById('search_go');
    if ($?.fn?.jqGrid && table?.grid && !table.grid.hDiv.loading && year?.value && term?.value && query) {
      const grid = $('#tabGrid');
      if (!requested) {
        requested = true;
        grid.one('jqGridLoadComplete.toolkitExams', (_, response) => {
          const type = grid.jqGrid('getGridParam', 'datatype');
          const reader = grid.jqGrid('getGridParam', type === 'local' ? 'localReader' : 'jsonReader');
          const read = field => $.jgrid.getAccessor(response, reader[field]);
          const count = String(read('records')).trim();
          const pages = String(read('total')).trim();
          const items = read('root');
          if (/^\d+$/.test(count) && Array.isArray(items) && items.length === Number(count) &&
              (pages === '1' || (items.length === 0 && pages === '0'))) {
            expected = items.length;
          } else {
            clearInterval(timer);
            send({status: 'error', message: '学校未返回完整的考试安排'});
          }
        });
        grid.jqGrid('setGridParam', {rowNum: 1000, page: 1});
        query.click();
        return;
      }
      if (expected !== null) {
        const rows = Array.from(table.querySelectorAll('tr.jqgrow')).map(row => {
          const data = {};
          for (const field of columns) {
            const cell = row.querySelector('td[aria-describedby="tabGrid_' + field + '"]');
            if (!cell) return null;
            data[field] = cell.textContent.trim();
          }
          return data;
        });
        if (rows.length === expected && rows.every(row => row?.kcmc)) {
          clearInterval(timer);
          const label = year.selectedOptions[0].textContent.trim() + '学年第' +
            term.selectedOptions[0].textContent.trim() + '学期';
          send({status: 'ok', term: year.value + '/' + term.value, label, rows});
          return;
        }
      }
    }
    if (attempts >= 80) {
      clearInterval(timer);
      send({status: 'error', message: '考试安排未完整载入，请重试'});
    }
  }, 400);
})();
