// Writes parity fixtures for sql-formatter. Offline: node parity/harness/sql-formatter/harness.mjs
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { runSqlTool, minifySql } from "./reference.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.resolve(here, "../../fixtures/sql-formatter");
fs.mkdirSync(outDir, { recursive: true });

const DIALECTS = ["sql", "postgresql", "mysql", "mariadb", "sqlite", "transactsql", "plsql", "bigquery", "snowflake", "redshift", "spark", "duckdb", "trino"];

const SAMPLE =
  "select u.id, u.name, count(o.id) as orders, sum(o.total) as revenue from users u left join orders o on o.user_id = u.id and o.status = 'paid' where u.created_at >= '2026-01-01' and u.country in ('US','CA') group by u.id, u.name having count(o.id) > 2 order by revenue desc limit 50;";

// Queries most dialects accept.
const common = [
  SAMPLE,
  "SELECT * FROM t",
  "select a, b, c from t where a = 1",
  "select distinct a from t order by a",
  "SELECT a,b FROM t1 INNER JOIN t2 ON t1.id=t2.id LEFT OUTER JOIN t3 ON t3.x = t2.x CROSS JOIN t4",
  "with cte as (select id, name from users where active = true), other as (select 1 as x) select * from cte join other on true",
  "select case when a > 0 then 'pos' when a < 0 then 'neg' else 'zero' end as sign, case b when 1 then 'one' end from t",
  "select * from t where x between 1 and 10 and y not between 2 and 3 or z is not null",
  "insert into users (id, name, email) values (1, 'Ada', 'ada@example.com'), (2, 'Bob', 'bob@example.com');",
  "update users set name = 'x', email = 'y' where id = 3;",
  "delete from users where id in (select user_id from bans);",
  "create table users (id int primary key, name varchar(100) not null, created_at timestamp default current_timestamp);",
  "select count(*), sum(x) over (partition by y order by z rows between unbounded preceding and current row) from t",
  "select a from t1 union all select a from t2 union select b from t3",
  "select * from (select a, b from t where c > (select max(c) from u)) sub where sub.a = 1",
  "-- leading comment\nselect a, -- trailing comment\n  b /* inline */ from t\n/* block\n   comment */\nwhere c = 1",
  "/**\n * Doc comment\n * second line\n */\nselect 1",
  "select 1; select 2; select 3",
  "select a , b,c from t group by a , b having count( * ) > 1 order by 1 desc , 2 asc",
  "SELECT very_long_column_name_one, very_long_column_name_two, very_long_column_name_three FROM some_table_with_a_long_name",
  "select coalesce(a, b, c), nullif(x, 0), cast(y as varchar(20)), upper(trim(z)) from t",
  "select a from t where b like '%x%' and c in (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20)",
  "select 'it''s', 'tab\\there', \"quoted id\", 1.5e10, .5, -3, 0x1F from t",
  "select a+b-c*d/e, a<>b, a!=b, a<=b, a>=b, -x, - 5 from t",
  "SELECT\n\n  a\n\n\nFROM\n\n\tt\n",
  "select a from t where x = ? and y = ?",
  "Select A From T Where B = 'Mixed' And C Is Null Order By A Desc",
  "select t.*, u.name from t join u using (id)",
  "select exists (select 1 from t where t.a = u.a) from u",
  "select x from t limit 10 offset 20",
  "select * from t where (a = 1 or b = 2) and (c = 3 or (d = 4 and e = 5))",
  "select max(a) as m from t where b = 'é ü 日本語 😀'",
  "alter table users add column age int;",
  "drop table if exists users;",
  "select a.b.c, a.\"b\".c from t",
  "select",
  "select (",
  "select a from t where",
  "select 'unterminated",
  "select a from t ) x",
  "",
  "SELECT o.id, c.name, SUM(li.qty * li.price) AS total, COUNT(DISTINCT li.product_id) AS products FROM orders o JOIN customers c ON c.id = o.customer_id JOIN line_items li ON li.order_id = o.id WHERE o.created_at BETWEEN '2026-01-01' AND '2026-03-31' AND c.region IN ('EU', 'US') GROUP BY o.id, c.name HAVING SUM(li.qty * li.price) > 1000 ORDER BY total DESC, o.id;",
  "select id, row_number() over (partition by dept order by salary desc) as rn, lag(salary, 1) over w as prev from emp window w as (partition by dept order by hired)",
  "insert into archive select * from events where ts < now() - interval '30 days';",
  "update accounts a set balance = balance - 10 from transfers t where t.account_id = a.id and t.done = false;",
  "create view v as select a, b from t where c is not null;",
  "select a from t where x = 1 and (y = 2 or z = 3) and not exists (select 1 from u where u.id = t.id)",
  "select coalesce(max(price), 0) as top_price, min(price) filter (where price > 0) from products",
  "select * from t order by a desc nulls first, b asc nulls last limit 5",
  "select /* sql-formatter-disable */ a   ,   b /* sql-formatter-enable */ from t",
  "select 1e5, 1.5E-3, 1e5.5, 0b101, 0xDEADBEEF, 12abc from t",
  "select naïve_col, 名前, émoji_😀 from tbl",
  "select a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, p, q, r, s, t, u, v, w, x, y, z from alphabet",
  "select func(a, b, c), other_func(very_long_argument_number_one, very_long_argument_number_two) from t",
  "select * from t1, t2, t3 where t1.a = t2.a and t2.b = t3.b",
  "select a\n from t",
  "SELECT CASE WHEN EXISTS (SELECT 1 FROM t WHERE t.a = 1) THEN 'y' ELSE 'n' END",
  "select -1, +2, a - -3, b--comment\n from t",
];

const specific = {
  postgresql: [
    "select a::int, b::text[], c->>'key', d #> '{a,b}', e @> '{1}' from t where f ~* 'x' and g is distinct from h",
    "create or replace function f(x int) returns int as $$ begin return x + 1; end; $$ language plpgsql;",
    "select $1, $2 from t where a = $1",
    "insert into t (a) values (1) on conflict (a) do update set b = excluded.b returning *;",
    "select arr[1], arr[1:2] from t",
    "select E'esc\\'aped', U&'\\0041', B'101', X'FF' from t",
    "select 1_000_000, a OPERATOR(pg_catalog.+) b from t",
    "select * from t where a ilike 'x%' fetch first 10 rows only",
    "/* outer /* nested */ still comment */ select 1",
  ],
  mysql: [
    "select @a := 1, @@session.sql_mode, @`quoted var` from t # hash comment\nwhere b = \"dq string\" and c = 'it\\'s'",
    "select * from `my table` where `id` = 1 limit 5, 10",
    "insert into t (a, b) values (1, 2) on duplicate key update b = values(b);",
    "select a xor b, a <=> b, a ->> '$.x' from t",
    "update t set a = 1 where b = 2 order by c limit 1",
  ],
  mariadb: ["select * from `t` where a = 1 limit 1", "select @x, @@global.y from t"],
  sqlite: [
    "select * from [my table] where a = :name and b = @other and c = ?1 and d = $tcl::var(x)",
    "create table t (id integer primary key autoincrement, name text) without rowid;",
    "select a == b, a || b from t",
  ],
  transactsql: [
    "select top 10 [name], @param from [dbo].[users] where id = @id",
    "declare @x int = 5; select @x;",
    "select a from t order by a offset 10 rows fetch next 5 rows only",
    "select N'unicode', {fn now()} from t",
    "select a::b from t",
  ],
  plsql: [
    "select q'[it's]', q'{x}', N'nstr' from dual where a = :1 and b = :name and c = &var",
    "begin dbms_output.put_line('hi'); end;",
    "select * from t start with a is null connect by prior id = parent_id",
    "select a from t where rownum <= 10 order by a nulls last",
  ],
  bigquery: [
    "select * from `project.dataset.table` where _PARTITIONTIME > timestamp('2026-01-01')",
    "select struct<a int64, b string>(1, 'x'), array<int64>[1, 2], arr[offset(0)] from t",
    "select r'raw\\n', b'bytes', '''triple''', \"\"\"triple dq\"\"\", @param, @@error.message from t",
    "select * from t qualify row_number() over (partition by a order by b) = 1",
    "select my-project.dataset.table.col from my-project.dataset.table",
  ],
  snowflake: [
    "select $1, $col, a:b.c, a::variant from @stage/path // slash comment\nwhere x = $$dollar string$$",
    "create or replace table t (a number(10,2), b varchar) cluster by (a);",
    "select * from t, lateral flatten(input => t.arr) f",
  ],
  redshift: ["select a::int, #temp.x from #temp where b = $1", "select listagg(a, ',') within group (order by a) from t"],
  spark: [
    "select ${var}, `col` from t where a <=> b and r'raw' = X'0F'",
    "select window(ts, '5 minutes'), items from t lateral view explode(arr) as items",
    "create table t (a int) row format delimited collection items terminated by ','",
  ],
  duckdb: [
    "select {'a': 1}, [1, 2, 3], a // 2, a ** 2, $1, $name from t where b ~~ 'x%'",
    "select * from read_csv_auto('file.csv') where 1_000 > a::int",
    "select struct_pack(a := 1), list_value(1, 2) from t",
  ],
  trino: ["select a -> 'b', x => 1, map(array['a'], array[1]) from t", "select * from t tablesample bernoulli (10)"],
};

const cases = [];
const add = (text, opts) => cases.push({ text, ...opts, result: runSqlTool(text, { mode: "format", ...opts }) });
for (const language of DIALECTS) {
  for (const text of [...common, ...(specific[language] ?? [])]) {
    add(text, { language, keywordCase: "upper", tabWidth: 2, useTabs: false, denseOperators: false });
  }
  for (const text of [common[0], common[5], common[6], common[15], common[23], ...(specific[language] ?? []).slice(0, 2)]) {
    add(text, { language, keywordCase: "lower", tabWidth: 4, useTabs: false, denseOperators: true });
    add(text, { language, keywordCase: "preserve", tabWidth: 2, useTabs: true, denseOperators: false });
  }
}

const minifyInputs = [
  ...common,
  ...Object.values(specific).flat(),
  "select a -- c\n , b # h\n from /* x */ t ; ",
  "select 'a''b', \"c\"\"d\", `e`, [f g], x.y, 1.5e3, 0xFF, :p, $1, @v, ? from t",
  "select\t\n\r a from t",
  "select 'unterminated",
  "/* never closed",
  "a  +  b  -  c",
  "select é from ü",
];
const minifyCases = minifyInputs.map((text) => ({ text, out: text.trim() ? minifySql(text) : "" }));

fs.writeFileSync(path.join(outDir, "format.json"), JSON.stringify(cases, null, 1) + "\n");
fs.writeFileSync(path.join(outDir, "minify.json"), JSON.stringify(minifyCases, null, 1) + "\n");
const errors = cases.filter((c) => c.result.error).length;
console.log(`format: ${cases.length} (${errors} errors), minify: ${minifyCases.length}`);
