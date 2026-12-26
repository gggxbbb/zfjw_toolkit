(function () {
  const {request} = window.__toolkitCalendar;
  const compact = node => (node?.textContent || '').replace(/\s/g, '');
  const dates = row => Array.from(row.querySelectorAll('td[id]')).filter(cell =>
    /^\d{4}-\d{2}-\d{2}$/.test(cell.id));

  function read() {
    const tables = Array.from(document.querySelectorAll('table')).filter(table =>
      compact(table.rows[0]).includes('学期') && compact(table.rows[0]).includes('至'));
    if (tables.length !== 1) return null;
    const table = tables[0];
    const monday = Array.from(table.rows).find(row => compact(row.cells[0]) === '一');
    if (!monday) return null;
    const firstMonday = dates(monday)[0]?.id;
    if (!firstMonday) return null;
    const holidays = dates(table).filter(cell => /寒假|暑假/.test(cell.title)).map(cell => cell.id);
    return {heading: compact(table.rows[0]), firstMonday, holidays};
  }

  let attempts = 0;
  function poll() {
    const calendar = read();
    if (calendar || ++attempts >= 20) {
      window.toolkitCapture.postMessage(JSON.stringify({request, ...calendar}));
    } else {
      setTimeout(poll, 200);
    }
  }
  poll();
})();
