(function () {
  if (window.__toolkitPortalTimer) return;
  let attempts = 0;
  const timer = window.__toolkitPortalTimer = setInterval(() => {
    attempts++;
    let frame;
    try {
      frame = document.getElementById('template-container')?.contentDocument;
    } catch (_) {
      frame = null;
    }
    const names = Array.from(frame?.querySelectorAll('.serviceBus__itemName') || []);
    const matches = names.filter(node => node.textContent.trim() === '教学管理平台');
    if (matches.length === 1) {
      clearInterval(timer);
      matches[0].closest('.serviceBus__item')?.click();
    } else if (attempts >= 20) {
      clearInterval(timer);
      window.toolkitCapture.postMessage(JSON.stringify({status:'portal'}));
    }
  }, 500);
})();
