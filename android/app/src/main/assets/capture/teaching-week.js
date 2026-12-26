(async function () {
  const {request, year, semester} = window.__toolkitCalendar;
  const node = selector => document.querySelector(selector);
  const text = element => (element?.textContent || '').replace(/\s/g, '');
  const send = fields => window.toolkitCapture.postMessage(JSON.stringify({request, ...fields}));
  const deadline = Date.now() + 8000;
  async function waitFor(read) {
    while (Date.now() < deadline) {
      const result = read();
      if (result) return result;
      await new Promise(resolve => setTimeout(resolve, 100));
    }
    return null;
  }

  // 学年和学期通过页面的选择器提交，选择后还须等待周课表刷新。
  async function choose(field, value) {
    if (text(node(field)) === value) return true;
    node(field + 'li')?.click();
    const option = await waitFor(() => Array.from(document.querySelectorAll('.van-picker-column__item'))
      .find(item => text(item) === value && item.getClientRects().length));
    if (!option) return false;
    option.click();
    if (!await waitFor(() => option.classList.contains('van-picker-column__item--selected'))) return false;
    const confirm = option.closest('.van-picker')?.querySelector('.van-picker__confirm');
    if (!confirm) return false;
    confirm.click();
    return waitFor(() => text(node(field)) === value && !option.getClientRects().length);
  }

  const matches = () => text(node('#xnm')) === year && text(node('#xqm')) === semester;
  const week = () => text(node('#zs'));
  const ready = await waitFor(() => text(node('#xnm')) && text(node('#xqm')));
  if (!ready) return send({});
  let previous = '';
  if (!matches()) {
    previous = week();
    node('a.icon.icon-4')?.click();
    if (!await choose('#xnm', year)) return send({});
    if (text(node('#xqm')) !== semester) {
      previous = week();
      if (!await choose('#xqm', semester)) return send({});
    }
    if (!matches()) return send({});
    node('#to-search')?.click();
  }
  let last = '', stable = 0;
  const range = await waitFor(() => {
    const current = week();
    if (!matches() || current === previous || !/^第\d+周\d{4}-/.test(current) || window.jQuery?.active > 0) {
      stable = 0;
      return null;
    }
    stable = current === last ? stable + 1 : 0;
    last = current;
    return stable >= 4 && current;
  });
  send(range ? {year: text(node('#xnm')), semester: text(node('#xqm')), week: range} : {});
})();
