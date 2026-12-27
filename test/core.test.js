const test = require('node:test');
const assert = require('node:assert/strict');
const c = require('../web/core');
const start = '2026-08-24';
const term = (items) => c.validate({ version: 1, start, items });
test('重复导入去重，学期末定位到有课周', () => {
  const rows = c.parseRows('英语,2,1,2,3-5周\n英语,2,1,2,3-5');
  const d = term(c.forImport(term([]), rows));
  assert.equal(d.items.length, 1);
  assert.equal(c.forImport(d, rows).length, 0);
  assert.equal(c.importDate(d, '2026-12-28'), '2026-09-07');
  assert.equal(c.importDate(d, '2026-09-09'), '2026-09-09');
});
test('北京校历跨年，周日仍属于上一周', () => {
  assert.equal(c.week(start, '2027-01-03'), 19);
  assert.equal(c.monday('2027-01-03'), '2026-12-28');
  assert.equal(c.week(start, '2026-08-23'), 0);
  assert.equal(c.week(start, start), 1);
});
test('分段、单双周及非法周次', () => {
  assert.deepEqual(c.weeks('1-5周(单),8周,10-14周(双)'), [1, 3, 5, 8, 10, 12, 14]);
  for (const bad of ['0', '1-31', '2-1', '3双', '1?', '']) assert.throws(() => c.weeks(bad));
});
test('主楼与其他教学楼两种作息', () => {
  const d = term(c.parseRows('物理,1,3,4,1-3,主楼\n英语,1,3,4,1-3,一教'));
  assert.deepEqual(
    c.on(d, start).map((x) => [x.begin, x.end]),
    [
      ['09:50', '11:25'],
      ['10:00', '11:35'],
    ],
  );
  assert.equal(c.conflicts(d).size, 2);
});
test('正方列表分组、合并节次、相同节次轮换及多段周次', () => {
  const line =
    ' 周数：1-3周,6周 校区:主校区 上课地点：A-0000  教师 ：甲老师 教学班：样例-001 教学班组成：示例 考核方式：考试 学分：2.0';
  const text =
    '星期\t节次\t课程信息\n星期一\n\n1-2\t\n基础数学\n\n' +
    line +
    '\n\n\n英语\n\n' +
    line.replace('1-3周,6周', '4-5周') +
    '\n星期二\n星期三\n5-6\t体育\n' +
    line;
  const d = term(c.parseRows(text));
  assert.equal(d.items.length, 3);
  assert.equal(c.on(d, start)[0].name, '基础数学');
  assert.equal(c.on(d, c.shift(start, 21))[0].name, '英语');
  assert.equal(c.on(d, c.shift(start, 2))[0].from, 5);
  assert.equal(c.conflicts(d).size, 0);
  assert.equal(JSON.stringify(d).includes('教学班'), false);
  assert.throws(() => c.parseRows(text.replace('5-6', '')));
  assert.throws(() => c.parseRows(text.replace('上课地点', '')));
});
test('正方 JSON、校验、考试冲突与待办隔离', () => {
  const items = c.parseRows(
    JSON.stringify({ kbList: [{ kcmc: '课程', xqj: '1', jcs: '1-2', zcd: '1-2周' }] }),
  );
  const d = term([
    ...items,
    c.make('exam', '考试', { date: start, begin: '09:30', end: '10:20' }),
    c.make('task', '待办', { done: true, date: start }),
  ]);
  assert.equal(c.conflicts(d).size, 2);
  assert.equal(c.on(d, start).length, 2);
  assert.throws(() => term([...items, ...items]));
  assert.throws(() => term(c.parseRows('坏数据,1,7,3,1-4')));
  assert.throws(() => term([c.make('task', '任务', { done: false, date: '2026-02-30' })]));
  assert.throws(() => c.validate({ ...d, start: '2026-08-25' }));
  assert.deepEqual(c.validate(JSON.parse(JSON.stringify(d))), d);
});
test('示例可独立查看，不依赖校内接口', () => {
  for (let i = 0; i < 7; i++) {
    const date = c.shift(start, i),
      d = c.validate(c.demo(date));
    assert.ok(c.on(d, date).length >= 3);
  }
});
