# Legacy schema

`data_agent-sakila.yml` 是切换到 Olist 之前的 Sakila schema 字典，仅作历史参考。

Sakila 业务表已经在 `infra/sql/olist/03_switch_to_olist.sql` 中删除，当前运行配置使用 `schema/data_agent-olist.yml`。不要在生产/本地开发中再把 `data-agent.schema.file` 指回这个文件。
