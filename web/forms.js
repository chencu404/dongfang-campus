'use strict';
const field = (label, name, value = '', type = 'text', attrs = '') =>
  `<label>${label}<input type="${type}" name="${name}" value="${h(value)}" ${attrs}></label>`;
const select = (label, name, values, value) =>
  `<label>${label}<select name="${name}">${values.map((x, i) => `<option value="${i + 1}" ${i + 1 === value ? 'selected' : ''}>${x}</option>`).join('')}</select></label>`;
const form = (act, contents, submit = '保存') =>
  `<form data-action="${act}">${contents}<button class="primary wide" type="submit">${submit}</button></form>`;
const term = () =>
  field('第一教学周的周一', 'start', sample ? '2026-08-24' : data.start, 'date', 'required') +
  `<p>${sample ? '预填的是 2026–2027 学年第一学期，其他学期请修改。' : '修改后所有周课表都会相应移动。'} ${external(calendar, '核对校历')}</p>`;
function setup() {
  if (corrupted)
    return openPanel(
      '恢复数据',
      '<p>请先将原始内容复制保存，再尝试恢复。</p><textarea readonly>' +
        h(localStorage.getItem(key)) +
        '</textarea>' +
        btn('restore', '恢复备份', 'soft wide'),
    );
  openPanel(
    '启用个人课表',
    form('start', term() + '<p>示例课程、考试和待办不会进入个人课表。</p>', '创建空课表') +
      btn('import', '直接导入课表', 'soft wide') +
      btn('restore', '恢复个人备份', 'soft wide'),
  );
}
function settings() {
  openPanel(
    '课表设置',
    (sample ? btn('start', '使用我的课表', 'primary wide') : form('term', term(), '更新学期')) +
      btn('all', '全部课程', 'soft wide') +
      btn('import', '批量导入课表', 'soft wide') +
      (sample ? '' : btn('backup', '导出个人备份', 'soft wide')) +
      btn('restore', '从备份恢复', 'soft wide') +
      '<p>东方课表 0.1.0 · 第三方应用</p><p>课表仅存在本机，卸载或清理存储会丢失记录。仅在主动导入时读取课表，未接入自动同步。</p>' +
      external(times, '教务处上课时间表'),
  );
}
function manage() {
  const list = data.items
    .filter((x) => x.type === 'course')
    .sort((x, y) => x.day - y.day || x.from - y.from);
  openPanel(
    '全部课程',
    list
      .map((x) =>
        btn(
          'edit:' + x.id,
          `<b>${h(x.name)}</b><small>周${D[x.day - 1]} · ${x.from}–${x.to} 节 · 周次 ${h(x.weeks)}</small>`,
          'info block',
        ),
      )
      .join('') + btn('new:course', '添加课程', 'primary wide'),
  );
}
function editor(type, id) {
  const x = find(id) || {};
  const periods = Array.from({ length: 10 }, (_, i) => '第 ' + (i + 1) + ' 节');
  let body = field(kinds[type] + '名称', 'name', x.name, 'text', 'required maxlength="80"');
  if (type === 'course') {
    body += `<div class="trio">${select('星期', 'day', [...D], x.day || C.dow(date))}${select('开始', 'from', periods, x.from || 1)}${select('结束', 'to', periods, x.to || 2)}</div>`;
    body +=
      field('上课周次', 'weeks', x.weeks || '1-16', 'text', 'required maxlength="180"') +
      '<p>例如 1-16单、2-16双 或 1-4,7,9-12</p>';
    body += select(
      '第 3、4 节作息',
      'building',
      ['主楼 · 09:50 / 10:40', '一教、二教 · 10:00 / 10:50'],
      x.other ? 2 : 1,
    );
    body += field('授课教师', 'teacher', x.teacher);
  } else {
    body += field(
      type === 'task' ? '截止日期' : '考试日期',
      'date',
      x.date || (type === 'task' ? today() : date),
      'date',
      'required',
    );
    if (type === 'exam')
      body +=
        '<div class="pair">' +
        field('开始', 'begin', x.begin || '09:00', 'time', 'required') +
        field('结束', 'end', x.end || '11:00', 'time', 'required') +
        '</div>';
  }
  if (type !== 'task') body += field(type === 'exam' ? '考场及座位' : '上课地点', 'place', x.place);
  body += field('备注', 'note', x.note);
  openPanel(
    (sample ? '示例' : id ? '编辑' : '添加') + kinds[type],
    sample
      ? '<fieldset disabled>' + body + '</fieldset>' + btn('start', '使用我的课表', 'primary wide')
      : form('item:' + type + ':' + (id || ''), body) +
          (id ? btn('remove:' + id, '删除' + kinds[type], 'danger wide') : ''),
  );
}
function importer(content = '') {
  if (corrupted) return setup();
  if (content && $('dialog').open && $('textarea[name="raw"]')) {
    $('textarea[name="raw"]').value = content;
    $('#error').textContent = '';
    return;
  }
  const android = location.hostname === 'appassets.androidplatform.net';
  openPanel(
    '导入教务课表',
    form(
      'preview',
      `<p>登录教务系统，在「课表 → 更多 → 个人课表查询」选择学期，切到「列表」。${android ? '点击顶部「读取列表」。' : '从星期一开始复制整个列表，粘贴在下方。'}</p>
  ${android ? '<a class="primary wide" href="https://appassets.androidplatform.net/portal">打开学校教务系统</a>' : external(jw, '前往学校教务系统')}` +
        (sample ? term() : '') +
        `
  <textarea name="raw" required placeholder="粘贴正方课表列表或表格明细">${h(content)}</textarea>
  <details><summary>其他导入格式</summary><p>每行一门课，用制表符或英文逗号分隔。最后三列可省略。</p>
  <p>课程名、星期（1–7）、开始节、结束节、周次、地点、教师、作息楼栋</p>
  <p>例：高等数学,1,3,4,1-16单,一教 C201,林老师,一教</p>
  <p>也支持正方课表 JSON（kbList）。</p></details><p>请勿粘贴密码或登录凭据。楼栋不明确时使用主楼作息，可在导入后编辑。</p>`,
      '预览课程',
    ),
  );
}
let pending;
function backup() {
  const raw = JSON.stringify(data);
  openPanel(
    '个人备份',
    '<p>复制下方完整文本并妥善保管。备份包含所有个人课表、待办和考试信息，未加密。</p><textarea readonly>' +
      h(raw) +
      '</textarea>' +
      btn('copy', '复制全部', 'primary wide'),
  );
}
function restore() {
  openPanel(
    '恢复备份',
    form(
      'restore',
      '<label>粘贴东方课表个人备份<textarea name="raw" required></textarea></label>',
      '检查备份',
    ),
  );
}
function preview(next, items, replace) {
  C.validate(next);
  const conflict = C.conflicts(next);
  pending = next;
  openPanel(
    replace ? '确认恢复' : '确认导入',
    `<p>第一周周一 · ${next.start}，共 ${items.length} 条记录。${replace ? '将覆盖本机全部数据。' : sample ? '示例内容将被清除。' : '将追加到个人课表。'}</p>
    ${btn('confirm', replace ? '确认覆盖并恢复' : '确认导入', 'primary wide')}
    ${items.map((x) => `<div class="block"><b>${h(x.name)}</b><small>${x.type === 'course' ? '周' + D[x.day - 1] + ' ' + x.from + '–' + x.to + ' 节 · 周次 ' + h(x.weeks) + ' · ' + (x.other ? '一教/二教' : '主楼') : x.date} ${h(x.place)} ${conflict.has(x.id) ? ' · 时间冲突' : ''}</small></div>`).join('')}`,
  );
}
function fail(err) {
  if ($('dialog').open) $('#error').textContent = err.message;
  else notice(err.message);
}
document.addEventListener('submit', (e) => {
  e.preventDefault();
  const [act, type, id] = e.target.dataset.action.split(':');
  const v = Object.fromEntries(new FormData(e.target));
  try {
    if (act === 'start' || act === 'term') {
      commit({ version: 1, start: v.start, items: sample ? [] : data.items }, '学期已设置');
      date = C.week(data.start, today()) < 1 ? data.start : today();
      tab = 'week';
      render();
    }
    if (act === 'item') {
      const x = C.make(type, v.name.trim(), { ...v, name: v.name.trim() });
      if (id) x.id = id;
      if (type === 'course') {
        x.day = +v.day;
        x.from = +v.from;
        x.to = +v.to;
        x.other = v.building === '2';
        delete x.building;
      }
      if (type === 'task') x.done = find(id)?.done || false;
      const next = C.validate({ ...data, items: [...data.items.filter((y) => y.id !== id), x] });
      const clash = C.conflicts(next).has(x.id);
      if (!id) {
        if (type === 'course') {
          date = C.shift(data.start, (C.weeks(x.weeks)[0] - 1) * 7 + x.day - 1);
          tab = 'week';
        } else {
          study = type;
          tab = 'learn';
        }
      }
      commit(next, clash ? '已保存，存在时间冲突，请核对' : '已保存');
    }
    if (act === 'preview') {
      const base = { version: 1, start: v.start || data.start, items: sample ? [] : data.items };
      const items = C.forImport(base, C.parseRows(v.raw));
      if (!items.length) throw Error('这些课程已在课表中，无需重复导入');
      preview({ ...base, items: base.items.concat(items) }, items, false);
    }
    if (act === 'restore') {
      const next = C.validate(JSON.parse(v.raw));
      preview(next, next.items, true);
    }
  } catch (err) {
    fail(err);
  }
});
document.addEventListener('click', (e) => {
  const hit = e.target.closest('[data-act]');
  if (!hit) return;
  const [act, arg] = hit.dataset.act.split(':');
  try {
    if (act in tabs) {
      tab = act;
      if (tab === 'home') date = today();
    } else
      switch (act) {
        case 'prev':
          date = C.shift(date, -7);
          break;
        case 'next':
          date = C.shift(date, 7);
          break;
        case 'today':
          date = today();
          break;
        case 'go':
          tab = 'home';
          date = arg;
          break;
        case 'day':
          date = arg;
          break;
        case 'tasks':
        case 'exams':
          tab = 'learn';
          study = act === 'tasks' ? 'task' : 'exam';
          break;
        case 'close':
          return $('dialog').close();
        case 'start':
          return setup();
        case 'settings':
          return settings();
        case 'import':
          return importer();
        case 'all':
          return manage();
        case 'backup':
          return backup();
        case 'copy': {
          const t = $('textarea');
          t.focus();
          t.select();
          t.setSelectionRange(0, t.value.length);
          return notice(document.execCommand('copy') ? '已复制备份' : '请长按选择复制');
        }
        case 'restore':
          return restore();
        case 'confirm':
          date = C.importDate(pending, today());
          tab = 'week';
          return commit(pending, '导入成功');
        case 'add':
          return openPanel(
            '新建',
            Object.entries(kinds)
              .map(([k, n]) => btn('new:' + k, icon('add') + ' 添加' + n, 'soft wide'))
              .join('') + btn('import', icon('import') + ' 导入课表', 'soft wide'),
          );
        case 'edit':
          return editor(find(arg).type, arg);
        case 'new':
          return sample ? setup() : editor(arg);
        case 'toggle': {
          const next = {
            ...data,
            items: data.items.map((x) => (x.id === arg ? { ...x, done: !x.done } : x)),
          };
          if (sample) {
            data = next;
            render();
            return;
          }
          return commit(next, '待办已更新');
        }
        case 'remove':
          return openPanel(
            '确认删除？',
            '<p>' +
              h(find(arg).name) +
              ' 将从本机删除。</p>' +
              btn('delete:' + arg, '确认删除', 'danger wide') +
              btn('close', '取消', 'soft wide'),
          );
        case 'delete':
          return commit({ ...data, items: data.items.filter((x) => x.id !== arg) }, '已删除');
      }
    render();
    if (!['day', 'prev', 'next'].includes(act)) window.scrollTo(0, 0);
  } catch (err) {
    fail(err);
  }
});
let previous = today();
function refresh() {
  if ($('dialog').open) return;
  if (previous !== today()) {
    if (date === previous) date = today();
    previous = today();
  }
  if (tab === 'home') render();
}
render();
setInterval(refresh, 30000);
document.addEventListener('visibilitychange', () => {
  if (!document.hidden) refresh();
});
