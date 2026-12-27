'use strict';
const Campus = (() => {
  const slots = [
    '08:00-08:45',
    '08:50-09:35',
    '09:50-10:35',
    '10:40-11:25',
    '13:10-13:55',
    '14:00-14:45',
    '15:00-15:45',
    '15:50-16:35',
    '17:30-18:15',
    '18:20-19:05',
  ];
  function slot(n, other) {
    return ((other && { 3: '10:00-10:45', 4: '10:50-11:35' }[n]) || slots[n - 1]).split('-');
  }
  // Dates are civil days. Use UTC arithmetic on the Beijing calendar labels.
  const dayMs = 86400000;
  const iso = (t) => new Date(t).toISOString().slice(0, 10);
  const shift = (d, n) => iso(Date.parse(d) + n * dayMs);
  const dow = (d) => new Date(d).getUTCDay() || 7;
  const monday = (d) => shift(d, 1 - dow(d));
  const diff = (a, b) => (Date.parse(a) - Date.parse(b)) / dayMs;
  const week = (start, d) => Math.floor(diff(d, start) / 7) + 1;
  const now = () => new Date(Date.now() + 8 * 3600000).toISOString();
  const validDate = (d) =>
    typeof d === 'string' &&
    /^20\d\d-\d\d-\d\d$/.test(d) &&
    isFinite(Date.parse(d)) &&
    shift(d, 0) === d;
  function requireThat(ok, msg) {
    if (!ok) throw Error(msg);
  }
  function weeks(value) {
    const result = new Set();
    for (const part of String(value)
      .replace(/[\s周第()（）]/g, '')
      .split(/[,，、;；]/)) {
      const m = /^(\d{1,2})(?:[-~至—](\d{1,2}))?([单双]?)$/.exec(part);
      requireThat(m, '周次请填写 1-16、1-16单 或 1-4,7,9-12');
      const lo = +m[1],
        hi = +(m[2] || m[1]);
      requireThat(lo >= 1 && hi <= 30 && lo <= hi, '周次范围为 1 至 30');
      for (let i = lo; i <= hi; i++) if (!m[3] || m[3] === (i % 2 ? '单' : '双')) result.add(i);
    }
    requireThat(result.size, '所填周次没有上课日');
    return [...result].sort((a, b) => a - b);
  }
  function validate(data) {
    requireThat(
      data && data.version === 1 && validDate(data.start) && dow(data.start) === 1,
      '第一周请选周一（2000 至 2099 年）',
    );
    requireThat(Array.isArray(data.items) && data.items.length <= 1000, '最多支持 1000 条记录');
    const ids = new Set();
    const time = (s) => typeof s === 'string' && /^([01]\d|2[0-3]):[0-5]\d$/.test(s);
    for (const x of data.items) {
      requireThat(
        x && typeof x.id === 'string' && /^[a-zA-Z0-9_-]{1,64}$/.test(x.id) && !ids.has(x.id),
        '记录编号有误或重复',
      );
      ids.add(x.id);
      requireThat(
        ['course', 'exam', 'task'].includes(x.type) &&
          typeof x.name === 'string' &&
          x.name.trim() &&
          x.name.length <= 80,
        '请填写名称，最多 80 字',
      );
      for (const field of ['place', 'teacher', 'note'])
        requireThat(typeof x[field] === 'string' && x[field].length <= 500, '地点、教师或备注格式有误');
      if (x.type === 'course') {
        requireThat(
          [x.day, x.from, x.to].every(Number.isInteger) &&
            x.day >= 1 &&
            x.day <= 7 &&
            x.from >= 1 &&
            x.to <= 10 &&
            x.from <= x.to,
          '请检查星期和起止节次',
        );
        requireThat(
          typeof x.other === 'boolean' && typeof x.weeks === 'string' && x.weeks.length <= 180,
          '请检查上课地点和周次',
        );
        weeks(x.weeks);
      } else {
        requireThat(validDate(x.date), '请选择有效日期');
        if (x.type === 'exam')
          requireThat(time(x.begin) && time(x.end) && x.begin < x.end, '请检查考试的起止时间');
        else requireThat(typeof x.done === 'boolean', '请检查待办状态');
      }
    }
    return data;
  }
  const id = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 10);
  function make(type, name, opts = {}) {
    return { id: id(), type, name, place: '', teacher: '', note: '', ...opts };
  }
  function course(name, day, from, to, span, place = '', teacher = '', building = '') {
    return make('course', name, {
      day: +day,
      from: +from,
      to: +to,
      weeks: span,
      place,
      teacher,
      other: /^(一教|二教|[12]教)/.test(building || place),
    });
  }
  function on(data, date) {
    const w = week(data.start, date);
    return data.items
      .flatMap((x) => {
        if (x.type === 'task') return [];
        if (x.type === 'exam') return date === x.date ? [x] : [];
        if (dow(date) !== x.day || !weeks(x.weeks).includes(w)) return [];
        return [{ ...x, begin: slot(x.from, x.other)[0], end: slot(x.to, x.other)[1] }];
      })
      .sort((a, b) => a.begin.localeCompare(b.begin));
  }
  function conflicts(data) {
    const conflict = new Set();
    const byDate = new Map();
    for (const x of data.items) {
      if (x.type === 'task') continue;
      const dates =
        x.type === 'exam'
          ? [x.date]
          : weeks(x.weeks).map((w) => shift(data.start, (w - 1) * 7 + x.day - 1));
      for (const day of dates) {
        const list = byDate.get(day) || [];
        const begin = x.type === 'exam' ? x.begin : slot(x.from, x.other)[0];
        const end = x.type === 'exam' ? x.end : slot(x.to, x.other)[1];
        for (const y of list)
          if (y.begin < end && y.end > begin) {
            conflict.add(x.id);
            conflict.add(y.id);
          }
        list.push({ id: x.id, begin, end });
        byDate.set(day, list);
      }
    }
    return conflict;
  }
  // The list view merges period cells. A later entry may inherit its period,
  // but it must never inherit a period from the previous weekday.
  function parseList(raw) {
    const text = raw.replace(/[\ue000-\uf8ff\u200b]/g, '').replace(/\r/g, '\n');
    const items = [];
    const sections = text.split(/星期\s*([一二三四五六日天])/);
    for (let i = 1; i < sections.length; i += 2) {
      const day = '一二三四五六日'.indexOf(sections[i].replace('天', '日')) + 1;
      const pieces = sections[i + 1].split(/周数\s*[:：]/);
      let period;
      for (let j = 1; j < pieces.length; j++) {
        const before = pieces[j - 1]
          .trim()
          .split(/[\n\t]+/)
          .map((x) => x.trim())
          .filter(Boolean);
        const row = before.slice(-2).join(' ');
        const last = before.at(-1) || '';
        const match = /^(?:第\s*)?(\d{1,2})(?:\s*[-~]\s*(\d{1,2}))?节?\s+(.+)$/.exec(
          /^\d{1,2}(?:\s*-\s*\d{1,2})?节?$/.test(before.at(-2) || '') ? row : last,
        );
        if (match) period = [match[1], match[2] || match[1]];
        const name = (match ? match[3] : last).trim();
        const details = pieces[j].match(
          /^\s*([\s\S]*?)校区\s*[:：][\s\S]*?上课地点\s*[:：]([\s\S]*?)教师\s*[:：]([\s\S]*?)教学班\s*[:：]/,
        );
        requireThat(
          period && name && details && !/学号|教学班|学分[:：]/.test(name),
          '课表列表不完整，请从星期标题开始复制，保留全部字段',
        );
        items.push(
          course(name, day, ...period, details[1].trim(), details[2].trim(), details[3].trim()),
        );
      }
    }
    requireThat(
      items.length && items.length === text.match(/周数\s*[:：]/g).length,
      '未识别完整课表，请复制个人课表的「列表」视图',
    );
    return items;
  }
  function parseRows(raw) {
    requireThat(raw.trim() && raw.length < 500000, '请粘贴课表数据（小于 50 万字）');
    if (/周数\s*[:：]/.test(raw)) return parseList(raw);
    if (/^[{[]/.test(raw.trim())) {
      const obj = JSON.parse(raw);
      const rows = Array.isArray(obj) ? obj : obj.kbList;
      requireThat(Array.isArray(rows) && rows.length, '未找到正方 kbList 数据');
      return rows.map((x) => {
        const match = /^(\d+)(?:-(\d+))?节?$/.exec(x.jcs || x.jc || '');
        requireThat(match && x.zcd && x.kcmc, '正方数据缺少课程名、周次或节次');
        return course(x.kcmc, x.xqj, match[1], match[2] || match[1], x.zcd, x.cdmc || '', x.xm || '');
      });
    }
    const lines = raw
      .trim()
      .split(/\r?\n/)
      .filter((s) => s.trim());
    if (/^课程名[称]?[,\t]/.test(lines[0])) lines.shift();
    requireThat(lines.length, '请填写课程明细');
    return lines.map((line, i) => {
      const p = line.split(line.includes('\t') ? '\t' : ',').map((s) => s.trim());
      requireThat(
        p.length >= 5 && p.length <= 8,
        '第 ' + (i + 1) + ' 行列数不对，可从表格复制制表符分隔的行',
      );
      return course(...p);
    });
  }
  function forImport(data, items) {
    validate({ ...data, items });
    const signature = (x) =>
      JSON.stringify([x.name, x.day, x.from, x.to, weeks(x.weeks), x.place, x.teacher, x.other]);
    const seen = new Set(data.items.filter((x) => x.type === 'course').map(signature));
    return items.filter((x) => {
      const k = signature(x);
      if (seen.has(k)) return false;
      seen.add(k);
      return true;
    });
  }
  function importDate(data, today) {
    const scheduled = data.items.filter((x) => x.type === 'course').flatMap((x) => weeks(x.weeks));
    const w = week(data.start, today);
    if (!scheduled.length) return w < 1 ? data.start : today;
    if (scheduled.includes(w)) return today;
    return shift(data.start, (Math.min(...scheduled) - 1) * 7);
  }
  function demo(today) {
    const start = shift(monday(today), -35);
    const names = [
      '高等数学',
      '大学英语',
      '数据结构',
      '线性代数',
      '计算机网络',
      '大学体育',
      '程序设计',
      '数字电路',
    ];
    const rooms = [
      '主楼 A302',
      '一教 C205',
      '二教 E401',
      '主楼 A506',
      '二教 F302',
      '体育馆',
      '一教 B310',
      '二教 F407',
    ];
    const staff = ['林老师', '陈老师', '赵老师', '王老师', '李老师', '徐老师', '张老师', '周老师'];
    const items = [];
    [[0, 1, 2], [3, 4], [1, 5, 6], [2, 0, 7], [4, 3], [6], []].forEach((list, i) => {
      if (i + 1 === dow(today) && list.length < 3) list = [0, 1, 2];
      list.forEach((n, j) => {
        const f = [1, 3, 5][j];
        items.push(course(names[n], i + 1, f, f + 1, '1-18', rooms[n], staff[n]));
      });
    });
    items.push(
      make('task', '完成数据结构实验报告', { date: today, done: false }),
      make('task', '归还图书馆借阅的教材', { date: shift(today, 1), done: false }),
      make('exam', '大学英语期末考试', {
        date: shift(today, 3),
        begin: '15:00',
        end: '17:00',
        place: '主楼 A201',
        note: '座位 16 号',
      }),
    );
    return { version: 1, start, items };
  }
  return {
    slot,
    shift,
    dow,
    monday,
    diff,
    week,
    now,
    weeks,
    validate,
    make,
    on,
    conflicts,
    parseRows,
    forImport,
    importDate,
    demo,
  };
})();
if (typeof module !== 'undefined') module.exports = Campus;
