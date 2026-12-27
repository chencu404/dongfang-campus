'use strict';
const C = Campus;
const $ = (q) => document.querySelector(q);
const D = '一二三四五六日';
const h = (s) =>
  String(s ?? '').replace(
    /[&<>"']/g,
    (k) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[k],
  );
const md = (d) => +d.slice(5, 7) + '月' + +d.slice(8) + '日';
const today = () => C.now().slice(0, 10);
const clock = () => C.now().slice(11, 16);
const key = 'dongfang.v1';
let date = today(),
  tab = 'home',
  study = 'task',
  data,
  sample,
  timer,
  corrupted = false;
try {
  const saved = localStorage.getItem(key);
  sample = !saved;
  data = saved ? C.validate(JSON.parse(saved)) : C.demo(date);
} catch (e) {
  data = C.demo(date);
  sample = true;
  corrupted = true;
}
const icons = {
  home: 'M3 10 12 3l9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1Z',
  week: 'M5 5h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V7q0-2 2-2M3 10h18M8 3v4m8-4v4M8 14h2m4 0h2m-8 3h2',
  learn: 'M12 6Q7 3 2 5v14q5-2 10 1 5-3 10-1V5Q17 3 12 6v14M6 9l2 .4m-2 4 2 .4',
  school: 'M2 9l10-6 10 6H2Zm3 4v5m5-5v5m4-5v5m5-5v5M2 21h20',
  settings:
    'M3 7h3m5 0h10M3 17h10m5 0h3M11 7a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0m7 10a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0',
  add: 'M12 5v14M5 12h14',
  close: 'M6 6l12 12M6 18 18 6',
  left: 'm15 6-6 6 6 6',
  right: 'm9 6 6 6-6 6',
  place: 'M19 10q0 5-7 12Q5 15 5 10a7 7 0 1 1 14 0Zm-5 0a2 2 0 1 1-4 0 2 2 0 1 1 4 0',
  link: 'M6 18 18 6M7 6h11v11',
  check: 'm5 12 5 5 9-10',
  import: 'M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5',
  list: 'M9 6h12M9 12h12M9 18h12M3 5l1 1 2-2M3 11l1 1 2-2M3 17l1 1 2-2',
  time: 'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 7v5l4 2',
};
const icon = (i) => `<svg aria-hidden="true" viewBox="0 0 24 24"><path d="${icons[i]}"/></svg>`;
const btn = (action, content, cls = '', label = '') =>
  `<button type="button" class="${cls}" data-act="${action}" ${label ? 'aria-label="' + h(label) + '"' : ''}>${content}</button>`;
const ib = (act, i, name, cls = '') => btn(act, icon(i), 'square ' + cls, name);
const title = (name, tool = '') => `<div class="row"><h2>${name}</h2>${tool}</div>`;
const empty = (text) => `<p class="empty">${text}</p>`;
const tabs = { home: '今日', week: '课表', learn: '学习', school: '校园' };
const kinds = { course: '课程', exam: '考试', task: '待办' };
const tasks = () =>
  data.items
    .filter((x) => x.type === 'task')
    .sort((a, b) => Number(a.done) - Number(b.done) || a.date.localeCompare(b.date));
const exams = () =>
  data.items
    .filter((x) => x.type === 'exam')
    .sort((a, b) => (a.date + a.begin).localeCompare(b.date + b.begin));
const find = (id) => data.items.find((x) => x.id === id);
const weekLabel = (d) => {
  const w = C.week(data.start, d);
  return w < 1 ? '开学前' : w > 30 ? '学期外' : '第 ' + w + ' 周';
};
const color = (x) => (x.type === 'exam' ? 'exam' : 'c' + ((x.name.charCodeAt(0) + x.name.length) % 5));
const school = 'https://www.hljeu.edu.cn/';
const jw = 'https://jw.hljeu.edu.cn/jwglxt/xtgl/login_slogin.html';
const calendar = school + 'jw/1511/list.htm';
const times = school + 'jw/2017/0508/c714a9015/page.htm';
const external = (url, label) =>
  `<a href="${url}" target="_blank" rel="noopener noreferrer">${label}${icon('link')}</a>`;
function notice(text) {
  const node = $('#toast');
  node.textContent = text;
  node.hidden = false;
  clearTimeout(timer);
  timer = setTimeout(() => (node.hidden = true), 2900);
}
function openPanel(name, html) {
  $('#panel').innerHTML =
    title(name, ib('close', 'close', '关闭')) + html + '<p id="error" role="alert"></p>';
  if (!$('dialog').open) $('dialog').showModal();
  $('dialog').scrollTop = 0;
}
function commit(next, msg) {
  C.validate(next);
  localStorage.setItem(key, JSON.stringify(next));
  data = next;
  sample = false;
  corrupted = false;
  $('dialog').close();
  render();
  notice(msg);
}
function sampleBar() {
  if (!sample) return '';
  return `<div class="sample row"><span>${corrupted ? '本地数据无法读取，当前为示例，请勿覆盖原数据。' : '正在浏览示例课表'}</span>${btn('start', '使用我的课表 ' + icon('right'), 'link')}</div>`;
}
function picker() {
  const m = C.monday(date);
  return `<section class="box picker"><div class="row">${ib('prev', 'left', '上一周')}<b>${md(m)} – ${md(C.shift(m, 6))}　${weekLabel(date)}</b>${ib('next', 'right', '下一周')}</div>
    <div class="days">${[...D]
      .map((d, i) => {
        const val = C.shift(m, i),
          n = C.on(data, val).length;
        return btn(
          'day:' + val,
          `<span>${d}</span><strong>${+val.slice(-2)}</strong><i class="${n ? 'dot' : ''}"></i>`,
          (val === date ? 'active ' : '') + (val === today() ? 'today' : ''),
          md(val) + ' 星期' + d + ' ' + n + '项',
        );
      })
      .join('')}</div></section>`;
}
function taskList(list) {
  return (
    list
      .map(
        (
          x,
        ) => `<div class="line ${x.done ? 'done' : ''}">${ib('toggle:' + x.id, 'check', x.done ? '取消完成' : '标记完成', 'tick')}
    ${btn('edit:' + x.id, `<b>${h(x.name)}</b><small class="${!x.done && x.date < today() ? 'late' : ''}">${x.date === today() ? '今天' : md(x.date)}${!x.done && x.date < today() ? ' · 已逾期' : ''}</small>`, 'info')}</div>`,
      )
      .join('') || empty('暂无待办')
  );
}
function events(items) {
  return (
    items
      .map((x, i) => {
        const overlap = items.some((y, j) => i !== j && x.begin < y.end && x.end > y.begin);
        const live = date === today() && clock() >= x.begin && clock() < x.end;
        return btn(
          'edit:' + x.id,
          `<span class="time">${x.begin}<small>${x.end}</small></span>
      <span class="stripe"></span><span class="info"><b>${h(x.name)}</b><small>${icon('place')}${h(x.place || '地点待定')}${x.teacher ? ' · ' + h(x.teacher) : ''}</small></span>
      <span class="tag">${overlap ? '时间冲突' : live ? '进行中' : x.type === 'exam' ? '考试' : x.from + (x.from === x.to ? '' : '–' + x.to) + ' 节'}</span>`,
          'event ' + color(x),
        );
      })
      .join('') ||
    `<div class="empty">当天没有课程或考试<br>${btn('new:course', '添加课程', 'link')}</div>`
  );
}
function home() {
  const list = C.on(data, date);
  const next = list.find((x) => date > today() || (date === today() && clock() < x.end));
  let lead = md(date) + ' · 星期' + D[C.dow(date) - 1],
    big = list.length ? '当天安排已结束' : '今天没有课',
    sub = '留点时间给自己';
  if (next) {
    const active = date === today() && clock() >= next.begin;
    const min = (t) => +t.slice(0, 2) * 60 + +t.slice(-2);
    let gap = min(active ? next.end : next.begin) - min(clock());
    lead =
      (active ? '正在上课' : date === today() ? '下一节' : '首项安排') +
      '  ·  ' +
      next.begin +
      ' – ' +
      next.end;
    if (date === today() && gap < 120) lead += '  ·  ' + gap + ' 分钟后' + (active ? '下课' : '开始');
    big = next.name;
    sub = next.place || '地点待定';
  } else if (date !== today()) {
    big = md(date);
    sub = list.length ? '共 ' + list.length + ' 项安排' : '当天没有课';
  }
  const todo = tasks().filter((x) => !x.done);
  const exam = exams().find((x) => x.date > today() || (x.date === today() && x.end > clock()));
  return `<div class="layout"><div>
  <div class="hero"><small>${h(lead)}</small><h1>${h(big)}</h1><span>${icon(next ? 'place' : 'time')}${h(sub)}</span></div>
  ${picker()}
  <section class="box">${title(date === today() ? '今日安排' : md(date) + '安排', date === today() ? btn('week', '周课表 ' + icon('right'), 'link') : btn('today', '回到今天', 'link'))}
  ${events(list)}</section></div>
  <aside><section class="box">${title('待办事项 <em>' + todo.length + '</em>', btn('tasks', '全部 ' + icon('right'), 'link'))}
  ${taskList(todo.slice(0, 3))}${btn('new:task', icon('add') + ' 添加待办', 'soft wide')}</section>
  <section class="box">${title('近期考试', btn('exams', '查看 ' + icon('right'), 'link'))}
  ${exam ? btn('edit:' + exam.id, `<b>${h(exam.name)}</b><small>${md(exam.date)}　${exam.begin} – ${exam.end} · ${h(exam.place)}</small>`, 'info block') : empty('暂无考试安排')}</section>
  <section class="box links">${title('校园常用')}${external(jw, '教务管理系统')}${external(calendar, '学校校历')}</section></aside></div>`;
}
function weekly() {
  const m = C.monday(date),
    days = [...D].map((_, i) => C.shift(m, i)),
    lists = days.map((d) => C.on(data, d));
  const cell = (x, label) =>
    btn('edit:' + x.id, `<b>${h(x.name)}</b><small>${h(label)}</small>`, 'cell ' + color(x));
  let rows = `<tr><th>日期</th>${days.map((d, i) => `<th class="${d === today() ? 'late' : ''}">${btn('go:' + d, '周' + D[i] + '<br>' + d.slice(5).replace('-', '/'))}</th>`).join('')}</tr>`;
  if (lists.some((xs) => xs.some((x) => x.type === 'exam')))
    rows +=
      '<tr><th>考试</th>' +
      lists
        .map(
          (xs) =>
            '<td>' +
            xs
              .filter((x) => x.type === 'exam')
              .map((x) => cell(x, x.begin))
              .join('') +
            '</td>',
        )
        .join('') +
      '</tr>';
  for (let n = 1; n <= 10; n++) {
    rows += `<tr><th>${n}<small>${C.slot(n)[0]}${[3, 4].includes(n) ? '<br>' + C.slot(n, true)[0] : ''}</small></th>`;
    for (const xs of lists) {
      const active = xs.filter((x) => x.from <= n && x.to >= n);
      const simple = (x) => !xs.some((y) => y !== x && x.from <= y.to && y.from <= x.to);
      if (active.length === 1 && simple(active[0])) {
        const x = active[0];
        if (x.from === n)
          rows += `<td rowspan="${x.to - x.from + 1}">${cell(x, x.place + ' · ' + x.begin)}</td>`;
      } else rows += '<td>' + active.map((x) => cell(x, x.place)).join('') + '</td>';
    }
    rows += '</tr>';
  }
  return `<section class="box">${title(weekLabel(date), btn('import', icon('import') + ' 导入课表', 'link'))}
    <div class="row weekbar">${ib('prev', 'left', '上一周')}${md(m)} – ${md(days[6])}${btn('today', '本周', 'soft')}${ib('next', 'right', '下一周')}</div>
    <div class="gridwrap"><table>${rows}</table></div>
    <p>点日期查看当天。第 3、4 节依次列出主楼和一教、二教的上课时间。</p>
    ${btn('all', '管理全部课程', 'soft wide')}</section>`;
}
function learning() {
  const rows =
    study === 'task'
      ? taskList(tasks())
      : exams()
          .map((x) =>
            btn(
              'edit:' + x.id,
              `<b>${h(x.name)}</b><small>${x.date}　${x.begin} – ${x.end}　${h(x.place)}</small><small>${h(x.note)}</small>`,
              'info block',
            ),
          )
          .join('') || empty('暂无考试安排');
  return `<section class="box narrow">${title('学习计划', btn('new:' + study, icon('add') + ' 添加' + kinds[study], 'link'))}
    <div class="segments">${btn('tasks', '待办事项', study === 'task' ? 'on' : '')}${btn('exams', '考试安排', study === 'exam' ? 'on' : '')}</div>${rows}</section>`;
}
function schoolPage() {
  return `<section class="box links narrow">${title('黑龙江东方学院')}<p>在系统浏览器中访问学校网站，部分服务可能需要校园网。</p>
  ${[
    [jw, '教务管理系统 · 课表与成绩'],
    [calendar, '学校校历'],
    [times, '上课时间表'],
    [school + 'jw/1512/list.htm', '各教学单位联系方式'],
    [school + 'jw/main.htm', '教务处'],
    [school + 'lib/main.htm', '图书馆'],
    ['https://jy.hljeu.edu.cn/', '就业创业网'],
    [school, '学校官网'],
  ]
    .map(([url, n]) => external(url, n))
    .join('')}</section>`;
}
function render() {
  $('nav').innerHTML = Object.entries(tabs)
    .map(([k, v]) => btn(k, icon(k) + v, tab === k ? 'selected' : ''))
    .join('');
  $('#actions').innerHTML = ib('settings', 'settings', '设置') + ib('add', 'add', '新建', 'primary');
  $('main').innerHTML = sampleBar() + { home, week: weekly, learn: learning, school: schoolPage }[tab]();
}
