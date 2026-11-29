(function () {
  if (window.__toolkitExamTimer) clearInterval(window.__toolkitExamTimer);
  let attempts = 0;
  let gridLoaded = false;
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
        grid.one('jqGridLoadComplete.toolkitExams', () => { gridLoaded = true; });
        grid.jqGrid('setGridParam', {rowNum: 1000, page: 1});
        query.click();
        return;
      }
      if (gridLoaded) {
        const expected = Number(grid.jqGrid('getGridParam', 'records'));
        const lastPage = Number(grid.jqGrid('getGridParam', 'lastpage'));
        const rows = Array.from(table.querySelectorAll('tr.jqgrow')).map(row => {
          const data = {};
          for (const field of columns) {
            const cell = row.querySelector('td[aria-describedby="tabGrid_' + field + '"]');
            if (!cell) return null;
            data[field] = cell.textContent.trim();
          }
          return data;
        });
        if (Number.isInteger(expected) && expected >= 0 && rows.length === expected &&
            lastPage <= 1 && rows.every(row => row?.kcmc)) {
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
