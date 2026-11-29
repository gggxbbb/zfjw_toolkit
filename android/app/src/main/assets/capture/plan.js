(function () {
  if (window.__zfjwPlanTimer) clearInterval(window.__zfjwPlanTimer);
  var runId = (window.__zfjwPlanRunId || 0) + 1;
  window.__zfjwPlanRunId = runId;
  window.__zfjwPlanExpanded = false;
  window.__zfjwPlanLoaded = false;
  window.__zfjwPlanIncomplete = null;
  var requestedPlanId = window.__toolkitPlanId;
  function clean(v) { return String(v == null ? '' : v).replace(/[\s\u200b-\u200f\ufeff]/g, '').trim(); }
  function sourceId(grid, row) {
    if (!row || !row.id) return null;
    var prefix = grid.jqGrid('getGridParam', 'idPrefix') || '';
    var id = row.id.startsWith(prefix) ? row.id.slice(prefix.length) : row.id;
    var key = grid.jqGrid('getGridParam', 'keyName');
    var readerId = grid.jqGrid('getGridParam', 'jsonReader')?.id;
    // jqGrid 可以为缺少主键的行生成临时标识。
    if (!id.trim() || /^jqg\d+$/i.test(id) || (/^\d+$/.test(id) && !key && (!readerId || readerId === 'id'))) return null;
    return id;
  }
  function currentPlan(grid, rows) {
    var selection = grid.jqGrid('getGridParam', 'multiselect')
      ? grid.jqGrid('getGridParam', 'selarrrow') : [grid.jqGrid('getGridParam', 'selrow')];
    return selection.length === 1 ? rows.find(function (row) { return row.id === String(selection[0]); }) : null;
  }
  function report(p) {
    if (window.__zfjwPlanRunId !== runId) return;
    try { window.toolkitCapture.postMessage(JSON.stringify(p)); } catch (_) {}
  }
  var ticks = 0, readyTicks = 0, reloadTicks = 0, sent = false, selected = false, asked = false;
  var timer = window.__zfjwPlanTimer = setInterval(function () {
    if (sent) return clearInterval(timer);
    ticks++;
    var $ = window.jQuery;
    var grid = document.getElementById('kcxxGrid');
    var coursePanel = document.getElementById('messages');
    var courseTabIsActive = coursePanel && /(^|\s)active(\s|$)/.test(coursePanel.className);
    var selectedPlanId = null;
    if ($ && $.fn && $.fn.jqGrid) {
      var planGrid = document.getElementById('tabGrid');
      if (planGrid?.grid?.hDiv && !planGrid.grid.hDiv.loading) {
        var planQuery = $(planGrid);
        var plans = Array.from(planGrid.querySelectorAll('tr.jqgrow'));
        var activePlan = currentPlan(planQuery, plans);
        selectedPlanId = sourceId(planQuery, activePlan);
        if (!courseTabIsActive && !selected) {
          var total = Number(planQuery.jqGrid('getGridParam', 'records')) || 0;
          var matches = requestedPlanId
            ? plans.filter(function (row) { return sourceId(planQuery, row) === requestedPlanId; })
            : (total === 1 ? plans : []);
          if (matches.length === 1) {
            selected = true;
            if (activePlan !== matches[0]) {
              var checkbox = matches[0].querySelector('input[type=checkbox]');
              if (checkbox && !checkbox.checked) checkbox.click();
              else if (!checkbox) planQuery.jqGrid('setSelection', matches[0].id);
            }
            document.querySelector('a[href="#messages"]')?.click();
          } else if (ticks > 8 && !asked) {
            asked = true;
            report({status:'action', message:'请选择你的教学计划，并打开“课程信息”'});
          }
        }
      }
    }
    if (selected && !courseTabIsActive && ticks > 12 && !asked) {
      asked = true;
      report({status:'action', message:'请打开教学计划的“课程信息”'});
    }
    if (!grid || !courseTabIsActive || !$ || !$.fn || !$.fn.jqGrid) {
      if (ticks > 600) { clearInterval(timer); report({status:'error', message:'请选定教学计划并打开“课程信息”页'}); }
      return;
    }
    if (requestedPlanId && selectedPlanId !== requestedPlanId) {
      clearInterval(timer);
      report({status:'action', message:'请重新选择教学计划'});
      return;
    }
    var q = $('#kcxxGrid');
    if (!window.__zfjwPlanExpanded) {
      // 表格 DOM 出现不代表 jqGrid 已初始化；初次请求仍在进行时，
      // jqGrid 会忽略 reloadGrid。必须等它空闲后再标记并发起全量重载。
      if (!grid.p || !grid.grid || !grid.grid.hDiv || grid.grid.hDiv.loading) {
        readyTicks++;
        if (readyTicks > 120) {
          clearInterval(timer);
          report({status:'error', message:'等待课程表初始化或首次加载超时，请重新采集'});
        }
        return;
      }
      window.__zfjwPlanExpanded = true;
      reloadTicks = 0;
      report({status:'progress', message:'正在采集全部课程信息…'});
      q.one('jqGridLoadComplete.zfjwPlanCapture', function () {
        if (window.__zfjwPlanRunId === runId) window.__zfjwPlanLoaded = true;
      });
      q.jqGrid('setGridParam', {rowNum: 5000, page: 1}).trigger('reloadGrid');
      return;
    }
    reloadTicks++;
    if (!window.__zfjwPlanLoaded) {
      if (reloadTicks > 120) {
        clearInterval(timer);
        report({status:'error', message:'等待全量课程加载超时，请重新采集'});
      }
      return;
    }
    var rows = q.jqGrid('getGridParam', 'data') || [];
    var expected = Number(q.jqGrid('getGridParam', 'records')) || 0;
    var lastPage = Number(q.jqGrid('getGridParam', 'lastpage')) || 1;
    if ((expected && rows.length < expected) || lastPage > 1) {
      window.__zfjwPlanIncomplete = {actual: rows.length, expected: expected};
      rows = [];
    }
    // 部分正方版本只渲染 jqGrid DOM，不填充 data 参数；此时按列名回退。
    if (!rows.length) {
      rows = [];
      var domRows = document.querySelectorAll('#kcxxGrid tr.jqgrow');
      if ((expected && domRows.length < expected) || lastPage > 1) {
        window.__zfjwPlanIncomplete = {actual: domRows.length, expected: expected};
        domRows = [];
      }
      for (var i = 0; i < domRows.length; i++) {
        var domRow = {};
        var cells = domRows[i].querySelectorAll('td[aria-describedby^="kcxxGrid_"]');
        for (var j = 0; j < cells.length; j++) {
          var key = cells[j].getAttribute('aria-describedby').slice('kcxxGrid_'.length);
          domRow[key] = clean(cells[j].textContent);
        }
        if (domRow.kch || domRow.kcmc) rows.push(domRow);
      }
    }
    if (!rows.length) {
      if (reloadTicks > 120) {
        var partial = window.__zfjwPlanIncomplete;
        clearInterval(timer);
        report({
          status:'error',
          message:partial
            ? '课程尚未完整加载：已加载 ' + partial.actual + ' / ' + partial.expected + ' 门，请重新采集'
            : '课程表加载完成但无课程数据，请确认已选定教学计划后重新采集'
        });
      }
      return;
    }
    var result = rows.map(function (row) { var out = {}; for (var k in row) out[k] = clean(row[k]); return out; });
    var info = document.body.innerText || '';
    var program = (info.match(/年级：([^\s]+)\s*专业：([^\s]+)/) || []);
    sent = true; clearInterval(timer);
    report({status:'ok', courses:result, planId:selectedPlanId,
      programName: program.length ? program[1] + program[2] : '', graduationCredits:''});
  }, 500);
})();
