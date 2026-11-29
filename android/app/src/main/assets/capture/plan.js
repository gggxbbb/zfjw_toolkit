(function () {
  if (window.__zfjwPlanTimer) clearInterval(window.__zfjwPlanTimer);
  var runId = (window.__zfjwPlanRunId || 0) + 1;
  window.__zfjwPlanRunId = runId;
  window.__zfjwPlanExpanded = false;
  window.__zfjwPlanLoaded = false;
  var expectedCourses = null;
  var requestedPlanId = window.__toolkitPlanId;
  function clean(v) { return String(v == null ? '' : v).replace(/[\s\u200b-\u200f\ufeff]/g, '').trim(); }
  function sourceId(grid, row) {
    if (!row) return null;
    var key = grid.jqGrid('getGridParam', 'keyName');
    var readerId = grid.jqGrid('getGridParam', 'jsonReader')?.id;
    if (!key && typeof readerId === 'string' && readerId !== 'id') key = readerId;
    if (!key) return null;
    // 学校的培养方案主键在数据列中，页面行号可能随每次查询变化。
    var value = grid.jqGrid('getRowData', row.id)[key];
    if (value == null || value === '') value = grid.jqGrid('getLocalRow', row.id)?.[key];
    return typeof value === 'string' || typeof value === 'number' ? String(value).trim() || null : null;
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
  var ticks = 0, readyTicks = 0, reloadTicks = 0, sent = false, selectedAt = 0, asked = false;
  var timer = window.__zfjwPlanTimer = setInterval(function () {
    if (sent) return clearInterval(timer);
    ticks++;
    var $ = window.jQuery;
    var grid = document.getElementById('kcxxGrid');
    var coursePanel = document.getElementById('messages');
    var courseTabIsActive = coursePanel && /(^|\s)active(\s|$)/.test(coursePanel.className);
    var selectedPlanId = null;
    var onlyPlan = false;
    if ($ && $.fn && $.fn.jqGrid) {
      var planGrid = document.getElementById('tabGrid');
      if (planGrid?.grid?.hDiv && !planGrid.grid.hDiv.loading) {
        var planQuery = $(planGrid);
        var plans = Array.from(planGrid.querySelectorAll('tr.jqgrow'));
        var activePlan = currentPlan(planQuery, plans);
        var total = Number(planQuery.jqGrid('getGridParam', 'records'));
        onlyPlan = total === 1 && Number(planQuery.jqGrid('getGridParam', 'lastpage')) === 1 && plans.length === 1;
        selectedPlanId = sourceId(planQuery, onlyPlan ? plans[0] : activePlan);
        if (!courseTabIsActive && !selectedAt && total > 0 && plans.length > 0) {
          var matches = onlyPlan ? plans : plans.filter(function (row) {
            return requestedPlanId && sourceId(planQuery, row) === requestedPlanId;
          });
          if (matches.length === 1) {
            selectedAt = ticks;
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
    if (selectedAt && !courseTabIsActive && ticks - selectedAt > 12 && !asked) {
      asked = true;
      report({status:'action', message:'请打开教学计划的“课程信息”'});
    }
    if (!grid || !courseTabIsActive || !$ || !$.fn || !$.fn.jqGrid) {
      if (ticks > 600) { clearInterval(timer); report({status:'error', message:'请选定教学计划并打开“课程信息”页'}); }
      return;
    }
    if (requestedPlanId && !onlyPlan && selectedPlanId !== requestedPlanId) {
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
      q.one('jqGridLoadComplete.zfjwPlanCapture', function (_, response) {
        if (window.__zfjwPlanRunId !== runId) return;
        var type = q.jqGrid('getGridParam', 'datatype');
        var reader = q.jqGrid('getGridParam', type === 'local' ? 'localReader' : 'jsonReader');
        var read = field => $.jgrid.getAccessor(response, reader[field]);
        var count = String(read('records')).trim();
        var pages = String(read('total')).trim();
        var items = read('root');
        if (!/^\d+$/.test(count) || pages !== '1' || !Array.isArray(items) || items.length !== Number(count) || !items.length) {
          clearInterval(timer);
          report({status:'error', message:'学校未返回完整的教学计划课程'});
          return;
        }
        expectedCourses = items.length;
        window.__zfjwPlanLoaded = true;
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
    // 部分正方版本只渲染 jqGrid DOM，不填充 data 参数；此时按列名回退。
    if (rows.length !== expectedCourses) {
      rows = [];
      var domRows = document.querySelectorAll('#kcxxGrid tr.jqgrow');
      for (var i = 0; i < domRows.length; i++) {
        var domRow = {};
        var cells = domRows[i].querySelectorAll('td[aria-describedby^="kcxxGrid_"]');
        for (var j = 0; j < cells.length; j++) {
          var key = cells[j].getAttribute('aria-describedby').slice('kcxxGrid_'.length);
          domRow[key] = clean(cells[j].textContent);
        }
        rows.push(domRow);
      }
    }
    if (rows.length !== expectedCourses) {
      clearInterval(timer);
      report({status:'error', message:'教学计划的课程数与学校返回的总数不符'});
      return;
    }
    var result = rows.map(function (row) { var out = {}; for (var k in row) out[k] = clean(row[k]); return out; });
    var info = document.body.innerText || '';
    var program = (info.match(/年级：([^\s]+)\s*专业：([^\s]+)/) || []);
    sent = true; clearInterval(timer);
    report({status:'ok', courses:result, planId:selectedPlanId, onlyPlan:onlyPlan,
      programName: program.length ? program[1] + program[2] : '', graduationCredits:''});
  }, 500);
})();
