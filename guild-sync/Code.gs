// 일랜 수첩 길드 공유용 구글 시트 스크립트
// 1) setup 함수를 한 번 실행해 키를 만들고  2) 웹 앱으로 배포하세요. 자세한 방법은 README.md 참고.

const SHEETS = {
  profiles: ['member', 'name', 'server', 'cls', 'level', 'cp', 'abil', 'ts'],
  raids: ['id', 'member', 'by', 'at', 'type', 'loc', 'items', 'memo', 'ts'],
  gd: ['id', 'member', 'by', 'date', 'rows', 'note', 'ts'],
};

function setup() {
  const ss = SpreadsheetApp.getActive();
  Object.keys(SHEETS).forEach(function (name) {
    const sh = ss.getSheetByName(name) || ss.insertSheet(name);
    if (sh.getLastRow() === 0) sh.appendRow(SHEETS[name]);
  });
  const props = PropertiesService.getScriptProperties();
  let key = props.getProperty('KEY');
  if (!key) {
    key = Utilities.getUuid().replace(/-/g, '').slice(0, 10);
    props.setProperty('KEY', key);
  }
  Logger.log('키: ' + key);
}

function getKey_() {
  return PropertiesService.getScriptProperties().getProperty('KEY');
}

function out_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

function read_(name, limit) {
  const sh = SpreadsheetApp.getActive().getSheetByName(name);
  if (!sh || sh.getLastRow() < 2) return [];
  const h = SHEETS[name];
  const last = sh.getLastRow();
  const start = Math.max(2, last - limit + 1);
  const vals = sh.getRange(start, 1, last - start + 1, h.length).getDisplayValues();
  return vals.map(function (r) {
    const o = {};
    h.forEach(function (k, i) { o[k] = r[i]; });
    return o;
  });
}

function doGet(e) {
  const p = (e && e.parameter) || {};
  const key = getKey_();
  if (!key || p.key !== key) return out_({ ok: false, error: '키가 맞지 않아요' });
  return out_({ ok: true, profiles: read_('profiles', 3000), raids: read_('raids', 3000), gd: read_('gd', 500) });
}

function doPost(e) {
  let b;
  try {
    b = JSON.parse(e.postData.contents);
  } catch (err) {
    return out_({ ok: false, error: '잘못된 요청' });
  }
  const key = getKey_();
  if (!key || b.key !== key) return out_({ ok: false, error: '키가 맞지 않아요' });
  const h = SHEETS[b.kind];
  if (!h) return out_({ ok: false, error: '알 수 없는 종류' });
  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const sh = SpreadsheetApp.getActive().getSheetByName(b.kind);
    if (!sh) return out_({ ok: false, error: 'setup을 먼저 실행하세요' });
    if (b.action === 'add') {
      const it = b.item || {};
      if (!it.ts) it.ts = Utilities.formatDate(new Date(), 'Asia/Seoul', 'yyyy-MM-dd HH:mm');
      if (h[0] === 'id' && it.id && sh.getLastRow() > 1) {
        const ids = sh.getRange(2, 1, sh.getLastRow() - 1, 1).getDisplayValues().map(function (r) { return r[0]; });
        if (ids.indexOf(String(it.id)) >= 0) return out_({ ok: true, dup: true });
      }
      sh.appendRow(h.map(function (k) {
        const v = it[k];
        const t = v === undefined || v === null ? '' : typeof v === 'object' ? JSON.stringify(v) : String(v);
        return "'" + t;
      }));
    } else if (b.action === 'delete' && h[0] === 'id') {
      const n = sh.getLastRow();
      if (n > 1) {
        const v = sh.getRange(2, 1, n - 1, 2).getDisplayValues();
        for (let i = v.length - 1; i >= 0; i--) {
          if (v[i][0] === String(b.id) && v[i][1] === String(b.member)) sh.deleteRow(i + 2);
        }
      }
    }
    return out_({ ok: true });
  } finally {
    lock.releaseLock();
  }
}
