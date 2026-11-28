# BIRD 评测报告

- 生成时间：2026-08-22 14:17:41
- 数据目录：`D:/download/dev/dev_20240627`
- 评测接口：`/bird/eval/question`

## 分数

| 难度 | 题数 | 正确题数 | EX |
| --- | ---: | ---: | ---: |
| simple | 925 | 716 | 77.41 |
| moderate | 464 | 299 | 64.44 |
| challenging | 145 | 92 | 63.45 |
| total | 1534 | 1107 | 72.16 |

## 运行摘要

- 评分题数：1534
- 生成失败：2
- 错题数量：427
- 生成 SQL 累计耗时：816m23s（并发执行，非墙钟时间）

## 生成失败

| question_id | db_id | 失败原因 |
| --- | --- | --- |
| 384 | card_games | agent execution failed: LLM 调用失败（已重试 3 次） |
| 584 | codebase_community | agent execution failed: LLM 调用失败（已重试 3 次） |

## 错题分析

### question_id=16

- 数据库：`california_schools`
- 难度：`simple`
- 问题：How many schools in merged Alameda have number of test takers less than 100?
- Evidence：-

预测 SQL：

```sql
SELECT COUNT(T1.CDSCode) FROM schools AS T1 INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T1.StatusType = 'Merged' AND T1.County = 'Alameda' AND T2.NumTstTakr < 100
```

标准 SQL：

```sql
SELECT COUNT(T1.CDSCode) FROM schools AS T1 INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T1.StatusType = 'Merged' AND T2.NumTstTakr < 100 AND T1.County = 'Lake'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=17

- 数据库：`california_schools`
- 难度：`simple`
- 问题：Rank schools by their average score in Writing where the score is greater than 499, showing their charter numbers.
- Evidence：Valid charter number means the number is not null

预测 SQL：

```sql
SELECT RANK() OVER (ORDER BY s.AvgScrWrite DESC) as rank, sch.CharterNum FROM satscores s JOIN schools sch ON s.cds = sch.CDSCode WHERE s.AvgScrWrite > 499 AND sch.CharterNum IS NOT NULL ORDER BY s.AvgScrWrite DESC
```

标准 SQL：

```sql
SELECT CharterNum, AvgScrWrite, RANK() OVER (ORDER BY AvgScrWrite DESC) AS WritingScoreRank FROM schools AS T1  INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T2.AvgScrWrite > 499 AND CharterNum is not null
```

- 预测执行：成功，50 行
- 标准执行：成功，50 行

### question_id=21

- 数据库：`california_schools`
- 难度：`simple`
- 问题：In Los Angeles how many schools have more than 500 free meals but less than 700 free or reduced price meals for K-12?
- Evidence：-

预测 SQL：

```sql
SELECT COUNT(T1.CDSCode) FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.City = 'Los Angeles' AND T1.[Free Meal Count (K-12)] > 500 AND T1.[FRPM Count (K-12)] < 700
```

标准 SQL：

```sql
SELECT COUNT(CDSCode) FROM frpm WHERE `County Name` = 'Los Angeles' AND `Free Meal Count (K-12)` > 500 AND `FRPM Count (K-12)`< 700
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=25

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：Name schools in Riverside which the average of average math score for SAT is grater than 400, what is the funding type of these schools?
- Evidence：Average of average math = sum(average math scores) / count(schools).

预测 SQL：

```sql
SELECT T1.School, T1.FundingType FROM schools AS T1 INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T1.City = 'Riverside' AND T2.AvgScrMath > 400
```

标准 SQL：

```sql
SELECT T1.sname, T2.`Charter Funding Type` FROM satscores AS T1 INNER JOIN frpm AS T2 ON T1.cds = T2.CDSCode WHERE T2.`District Name` LIKE 'Riverside%' GROUP BY T1.sname, T2.`Charter Funding Type` HAVING CAST(SUM(T1.AvgScrMath) AS REAL) / COUNT(T1.cds) > 400
```

- 预测执行：成功，9 行
- 标准执行：成功，6 行

### question_id=26

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：State the names and full communication address of high schools in Monterey which has more than 800 free or reduced price meals for ages 15-17?
- Evidence：Full communication address should include Street, City, State and zip code if any.

预测 SQL：

```sql
SELECT T1.School, T1.Street, T1.City, T1.State, T1.Zip FROM schools AS T1 INNER JOIN frpm AS T2 ON T1.CDSCode = T2.CDSCode WHERE T1.County = 'Monterey' AND T2.[School Type] = 'High Schools (Public)' AND T2.[FRPM Count (Ages 5-17)] > 800
```

标准 SQL：

```sql
SELECT T1.`School Name`, T2.Street, T2.City, T2.State, T2.Zip FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.County = 'Monterey' AND T1.`Free Meal Count (Ages 5-17)` > 800 AND T1.`School Type` = 'High Schools (Public)'
```

- 预测执行：成功，6 行
- 标准执行：成功，5 行

### question_id=27

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the average score in writing for the schools that were opened after 1991 or closed before 2000? List the school names along with the score. Also, list the communication number of the schools if there is any.
- Evidence：Communication number refers to phone number.

预测 SQL：

```sql
SELECT T2.School, T1.AvgScrWrite, T2.Phone FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T2.OpenDate > '1991-12-31' OR T2.ClosedDate < '2000-01-01'
```

标准 SQL：

```sql
SELECT T2.School, T1.AvgScrWrite, T2.Phone FROM schools AS T2 LEFT JOIN satscores AS T1 ON T2.CDSCode = T1.cds WHERE strftime('%Y', T2.OpenDate) > '1991' OR strftime('%Y', T2.ClosedDate) < '2000'
```

- 预测执行：成功，749 行
- 标准执行：成功，8574 行

### question_id=28

- 数据库：`california_schools`
- 难度：`challenging`
- 问题：Consider the average difference between K-12 enrollment and 15-17 enrollment of schools that are locally funded, list the names and DOC type of schools which has a difference above this average.
- Evidence：Difference between K-12 enrollment and 15-17 enrollment can be computed by `Enrollment (K-12)` - `Enrollment (Ages 5-17)`

预测 SQL：

```sql
WITH locally_funded_avg AS ( SELECT AVG("Enrollment (K-12)" - "Enrollment (Ages 5-17)") AS avg_diff FROM frpm WHERE "Charter Funding Type" = 'Locally funded' ) SELECT s.School, s.DOCType FROM frpm f JOIN schools s ON f.CDSCode = s.CDSCode WHERE (f."Enrollment (K-12)" - f."Enrollment (Ages 5-17)") > (SELECT avg_diff FROM locally_funded_avg)
```

标准 SQL：

```sql
SELECT T2.School, T2.DOC FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.FundingType = 'Locally funded' AND (T1.`Enrollment (K-12)` - T1.`Enrollment (Ages 5-17)`) > (SELECT AVG(T3.`Enrollment (K-12)` - T3.`Enrollment (Ages 5-17)`) FROM frpm AS T3 INNER JOIN schools AS T4 ON T3.CDSCode = T4.CDSCode WHERE T4.FundingType = 'Locally funded')
```

- 预测执行：成功，2313 行
- 标准执行：成功，57 行

### question_id=30

- 数据库：`california_schools`
- 难度：`simple`
- 问题：Which cities have the top 5 lowest enrollment number for students in grades 1 through 12?
- Evidence：K-12 refers to students in grades 1 through 12.

预测 SQL：

```sql
SELECT T1.City FROM schools AS T1 INNER JOIN frpm AS T2 ON T1.CDSCode = T2.CDSCode ORDER BY T2."Enrollment (K-12)" ASC LIMIT 5
```

标准 SQL：

```sql
SELECT T2.City FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode GROUP BY T2.City ORDER BY SUM(T1.`Enrollment (K-12)`) ASC LIMIT 5
```

- 预测执行：成功，5 行
- 标准执行：成功，5 行

### question_id=33

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：If there are any, what are the websites address of the schools with a free meal count of 1,900-2,000 to students aged 5-17? Include the name of the school.
- Evidence：-

预测 SQL：

```sql
SELECT T1.Website, T2."School Name" FROM schools AS T1 INNER JOIN frpm AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2."Free Meal Count (Ages 5-17)" BETWEEN 1900 AND 2000
```

标准 SQL：

```sql
SELECT T2.Website, T1.`School Name` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T1.`Free Meal Count (Ages 5-17)` BETWEEN 1900 AND 2000 AND T2.Website IS NOT NULL
```

- 预测执行：成功，3 行
- 标准执行：成功，2 行

### question_id=36

- 数据库：`california_schools`
- 难度：`challenging`
- 问题：Under whose administration is the school with the highest number of students scoring 1500 or more on the SAT? Indicate their full names.
- Evidence：full name means first name, last name; There are at most 3 administrators for each school; SAT Scores are greater or equal to 1500 refers to NumGE1500

预测 SQL：

```sql
SELECT T1.AdmFName1, T1.AdmLName1 FROM schools AS T1 JOIN satscores AS T2 ON T1.CDSCode = T2.cds ORDER BY T2.NumGE1500 DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.AdmFName1, T2.AdmLName1, T2.AdmFName2, T2.AdmLName2, T2.AdmFName3, T2.AdmLName3 FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode ORDER BY T1.NumGE1500 DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=37

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the complete address of the school with the lowest excellence rate? Indicate the Street, City, Zip and State.
- Evidence：Execellence Rate = NumGE1500 / NumTstTakr; complete address has Street, City, State, Zip code

预测 SQL：

```sql
SELECT s.Street, s.City, s.Zip, s.State FROM satscores sat JOIN schools s ON sat.cds = s.CDSCode WHERE sat.NumTstTakr > 0 ORDER BY CAST(sat.NumGE1500 AS REAL) / sat.NumTstTakr ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.Street, T2.City, T2.State, T2.Zip FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode ORDER BY CAST(T1.NumGE1500 AS REAL) / T1.NumTstTakr ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=43

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the average math score of the school with the lowest average score for all subjects, and in which county is it located?
- Evidence：Average score for all subjects can be computed by AvgScrMath + AvgScrRead + AvgScrWrite

预测 SQL：

```sql
SELECT AvgScrMath, cname FROM satscores WHERE (AvgScrMath + AvgScrRead + AvgScrWrite) = ( SELECT MIN(AvgScrMath + AvgScrRead + AvgScrWrite) FROM satscores )
```

标准 SQL：

```sql
SELECT T1.AvgScrMath, T2.County FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T1.AvgScrMath IS NOT NULL ORDER BY T1.AvgScrMath + T1.AvgScrRead + T1.AvgScrWrite ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=48

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the ratio of merged Unified School District schools in Orange County to merged Elementary School District schools?
- Evidence：Elementary School District refers to DOC = 52; Unified School District refers to DOC = 54.

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN DOC = '54' AND County = 'Orange' THEN 1 ELSE 0 END) AS REAL) / SUM(CASE WHEN DOC = '52' THEN 1 ELSE 0 END) FROM schools WHERE StatusType = 'Merged'
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN DOC = 54 THEN 1 ELSE 0 END) AS REAL) / SUM(CASE WHEN DOC = 52 THEN 1 ELSE 0 END) FROM schools WHERE StatusType = 'Merged' AND County = 'Orange'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=49

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：Which different county has the most number of closed schools? Please provide the name of each school as well as the closure date.
- Evidence：Closure date and closed date are synonyms; 'Closed' was mentioned in schools.StatusType.

预测 SQL：

```sql
SELECT County, School, ClosedDate FROM schools WHERE StatusType = 'Closed' AND County = (SELECT County FROM schools WHERE StatusType = 'Closed' GROUP BY County ORDER BY COUNT(*) DESC LIMIT 1)
```

标准 SQL：

```sql
SELECT DISTINCT County, School, ClosedDate FROM schools WHERE County = ( SELECT County FROM schools WHERE StatusType = 'Closed' GROUP BY County ORDER BY COUNT(School) DESC LIMIT 1 ) AND StatusType = 'Closed' AND school IS NOT NULL
```

- 预测执行：成功，879 行
- 标准执行：成功，858 行

### question_id=51

- 数据库：`california_schools`
- 难度：`simple`
- 问题：In which mailing street address can you find the school that has the lowest average score in reading? Also give the school's name.
- Evidence：-

预测 SQL：

```sql
SELECT T1.MailStrAbr, T2.sname FROM schools AS T1 INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T2.AvgScrRead = (SELECT MIN(T3.AvgScrRead) FROM satscores AS T3 INNER JOIN schools AS T4 ON T4.CDSCode = T3.cds)
```

标准 SQL：

```sql
SELECT T2.MailStreet, T2.School FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T1.AvgScrRead IS NOT NULL ORDER BY T1.AvgScrRead ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=53

- 数据库：`california_schools`
- 难度：`simple`
- 问题：How many test takers are there at the school/s whose mailing city address is in Fresno?
- Evidence：-

预测 SQL：

```sql
SELECT SUM(T1.NumTstTakr) FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T2.MailCity = 'Fresno'
```

标准 SQL：

```sql
SELECT T1.NumTstTakr FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T2.MailCity = 'Fresno'
```

- 预测执行：成功，1 行
- 标准执行：成功，32 行

### question_id=54

- 数据库：`california_schools`
- 难度：`simple`
- 问题：Please specify all of the schools and their related mailing zip codes that are under Avetik Atoian's administration.
- Evidence：-

预测 SQL：

```sql
SELECT School, MailZip FROM schools WHERE (AdmFName1 = 'Avetik' AND AdmLName1 = 'Atoian') OR (AdmFName2 = 'Avetik' AND AdmLName2 = 'Atoian')
```

标准 SQL：

```sql
SELECT School, MailZip FROM schools WHERE AdmFName1 = 'Avetik' AND AdmLName1 = 'Atoian'
```

- 预测执行：成功，5 行
- 标准执行：成功，1 行

### question_id=65

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the ratio in percentage of Santa Clara County schools that are locally funded compared to all other types of charter school funding?
- Evidence：Ratio in percentage = (count(locally funded schools in Santa Clara) / count(all funding type schools in Santa Clara) * 100%

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN FundingType = 'Locally funded' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) AS ratio FROM schools WHERE County = 'Santa Clara' AND FundingType IN ('Directly funded', 'Locally funded', 'Not in CS funding model')
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN FundingType = 'Locally funded' THEN 1 ELSE 0 END) AS REAL) * 100 / SUM(CASE WHEN FundingType != 'Locally funded' THEN 1 ELSE 0 END) FROM schools WHERE County = 'Santa Clara' AND Charter = 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=72

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：How many students from the ages of 5 to 17 are enrolled at the State Special School school in Fremont for the 2014-2015 academic year?
- Evidence：State Special School means EdOpsCode = 'SSS'

预测 SQL：

```sql
SELECT SUM(f."Enrollment (Ages 5-17)") AS student_count FROM frpm f JOIN schools s ON f.CDSCode = s.CDSCode WHERE s.EdOpsCode = 'SSS' AND s.City = 'Fremont' AND f."Academic Year" = '2014-2015'
```

标准 SQL：

```sql
SELECT T1.`Enrollment (Ages 5-17)` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.EdOpsCode = 'SSS' AND T2.City = 'Fremont' AND T1.`Academic Year` BETWEEN 2014 AND 2015
```

- 预测执行：成功，1 行
- 标准执行：成功，2 行

### question_id=74

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the lowest grade for the District Special Education Consortia School with National Center for Educational Statistics school district identification number of 0613360?
- Evidence：District Special Education Consortia School refers to EdOpsCode = 'SPECON'.

预测 SQL：

```sql
SELECT GSoffered FROM schools WHERE NCESDist = '0613360' AND EdOpsCode = 'SPECON'
```

标准 SQL：

```sql
SELECT MIN(T1.`Low Grade`) FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.NCESDist = '0613360' AND T2.EdOpsCode = 'SPECON'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=81

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：In which city can you find the school in the state of California with the lowest latitude coordinates and what is its lowest grade? Indicate the school name.
- Evidence：State of California refers to state = 'CA'

预测 SQL：

```sql
SELECT s.City, f."Low Grade", s.School FROM schools s JOIN frpm f ON s.CDSCode = f.CDSCode WHERE s.State = 'CA' AND s.Latitude = (SELECT MIN(Latitude) FROM schools WHERE State = 'CA')
```

标准 SQL：

```sql
SELECT T2.City, T1.`Low Grade`, T1.`School Name` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.State = 'CA' ORDER BY T2.Latitude ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=87

- 数据库：`california_schools`
- 难度：`challenging`
- 问题：What are the valid e-mail addresses of the administrator of the school located in the San Bernardino county, City of San Bernardino City Unified that opened between 1/1/2009 to 12/31/2010 whose school types are public Intermediate/Middle Schools and Unified Schools?
- Evidence：Intermediate/Middle Schools refers to SOC = 62; Unified School refers to DOC = 54; years between 2009 and 2010 can refer to 'between 1/1/2009 to 12/31/2010'

预测 SQL：

```sql
SELECT AdmEmail1 FROM schools WHERE County = 'San Bernardino' AND District = 'San Bernardino City Unified' AND SOC = '62' AND DOC = '54' AND OpenDate BETWEEN '2009-01-01' AND '2010-12-31'
```

标准 SQL：

```sql
SELECT T2.AdmEmail1, T2.AdmEmail2 FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.County = 'San Bernardino' AND T2.City = 'San Bernardino' AND T2.DOC = 54 AND strftime('%Y', T2.OpenDate) BETWEEN '2009' AND '2010' AND T2.SOC = 62
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=94

- 数据库：`financial`
- 难度：`challenging`
- 问题：List out the account numbers of female clients who are oldest and has lowest average salary, calculate the gap between this lowest average salary with the highest average salary?
- Evidence：Female means gender = 'F'; A11 refers to average salary; Gap = highest average salary - lowest average salary; If the person A's birthdate > B's birthdate, it means that person B is order than person A.

预测 SQL：

```sql
SELECT a.account_id, (SELECT MAX(A11) - MIN(A11) FROM district) AS gap FROM client c JOIN district d ON c.district_id = d.district_id JOIN disp dp ON c.client_id = dp.client_id JOIN account a ON dp.account_id = a.account_id WHERE c.gender = 'F' AND d.A11 = (SELECT MIN(A11) FROM district) AND c.birth_date = ( SELECT MIN(c2.birth_date) FROM client c2 JOIN district d2 ON c2.district_id = d2.district_id WHERE c2.gender = 'F' AND d2.A11 = (SELECT MIN(A11) FROM district) )
```

标准 SQL：

```sql
SELECT T1.account_id , ( SELECT MAX(A11) - MIN(A11) FROM district ) FROM account AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id INNER JOIN disp AS T3 ON T1.account_id = T3.account_id INNER JOIN client AS T4 ON T3.client_id = T4.client_id WHERE T2.district_id = ( SELECT district_id FROM client WHERE gender = 'F' ORDER BY birth_date ASC LIMIT 1 ) ORDER BY T2.A11 DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=95

- 数据库：`financial`
- 难度：`moderate`
- 问题：List out the account numbers of clients who are youngest and have highest average salary?
- Evidence：If the person A's birthdate < B's birthdate, it means that person B is younger than person A; A11 refers to average salary

预测 SQL：

```sql
SELECT a.account_id
FROM account a
JOIN disp dp ON a.account_id = dp.account_id
JOIN client c ON dp.client_id = c.client_id
JOIN district d ON c.district_id = d.district_id
WHERE d.A11 = (SELECT MAX(A11) FROM district)
AND c.birth_date = (SELECT MAX(c2.birth_date) FROM client c2 JOIN district d2 ON c2.district_id = d2.district_id WHERE d2.A11 = (SELECT MAX(A11) FROM district))
```

标准 SQL：

```sql
SELECT T1.account_id  FROM account AS T1 INNER JOIN disp AS T2 ON T1.account_id = T2.account_id INNER JOIN client AS T3 ON T2.client_id = T3.client_id INNER JOIN district AS T4 on T4.district_id = T1.district_id WHERE T2.client_id = ( SELECT client_id FROM client ORDER BY birth_date DESC LIMIT 1) GROUP BY T4.A11, T1.account_id
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=101

- 数据库：`financial`
- 难度：`simple`
- 问题：List out the accounts who have the earliest trading date in 1995 ?
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT account_id FROM trans WHERE date = (SELECT MIN(date) FROM trans WHERE date LIKE '1995%')
```

标准 SQL：

```sql
SELECT account_id FROM trans WHERE STRFTIME('%Y', date) = '1995' ORDER BY date ASC LIMIT 1
```

- 预测执行：成功，315 行
- 标准执行：成功，1 行

### question_id=102

- 数据库：`financial`
- 难度：`simple`
- 问题：State different accounts who have account opening date before 1997 and own an amount of money greater than 3000USD
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT t.account_id FROM trans AS t JOIN account AS a ON t.account_id = a.account_id WHERE a.date < '1997-01-01' AND t.balance > 3000
```

标准 SQL：

```sql
SELECT DISTINCT T2.account_id FROM trans AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id WHERE STRFTIME('%Y', T2.date) < '1997' AND T1.amount > 3000
```

- 预测执行：成功，3602 行
- 标准执行：成功，3591 行

### question_id=107

- 数据库：`financial`
- 难度：`simple`
- 问题：What is the gender of the oldest client who opened his/her account in the highest average salary branch?
- Evidence：Earlier birthdate refers to older age; A11 refers to average salary

预测 SQL：

```sql
SELECT c.gender FROM client c JOIN disp d ON c.client_id = d.client_id JOIN account a ON d.account_id = a.account_id JOIN district di ON a.district_id = di.district_id WHERE di.A11 = (SELECT MAX(A11) FROM district) ORDER BY c.birth_date ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.gender FROM district AS T1 INNER JOIN client AS T2 ON T1.district_id = T2.district_id ORDER BY T1.A11 DESC, T2.birth_date ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=109

- 数据库：`financial`
- 难度：`simple`
- 问题：How many clients opened their accounts in Jesenik branch were women?
- Evidence：A2 has region names; Woman and female share the same meaning; female refers to gender = 'F'

预测 SQL：

```sql
SELECT COUNT(DISTINCT client.client_id) FROM client JOIN disp ON client.client_id = disp.client_id JOIN account ON disp.account_id = account.account_id JOIN district ON account.district_id = district.district_id WHERE district.A2 = 'Jesenik' AND client.gender = 'F'
```

标准 SQL：

```sql
SELECT COUNT(T1.client_id) FROM client AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id WHERE T1.gender = 'F' AND T2.A2 = 'Jesenik'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=110

- 数据库：`financial`
- 难度：`simple`
- 问题：What is the disposition id of the client who made 5100 USD transaction in 1998/9/2?
- Evidence：-

预测 SQL：

```sql
SELECT d.disp_id FROM trans t JOIN disp d ON t.account_id = d.account_id WHERE t.amount = 5100 AND t.date = '1998-09-02'
```

标准 SQL：

```sql
SELECT T1.disp_id FROM disp AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN trans AS T3 ON T2.account_id = T3.account_id WHERE T3.date='1997-08-20' AND T3.amount = 5100
```

- 预测执行：成功，4 行
- 标准执行：成功，1 行

### question_id=115

- 数据库：`financial`
- 难度：`challenging`
- 问题：For the branch which located in the south Bohemia with biggest number of inhabitants, what is the percentage of the male clients?
- Evidence：Percentage of the male clients = DIVIDE(COUNT(male clients), COUNT(clients)) * 100; Male refers to gender = 'M', A3 is the region name. A4 contains the information about inhabitants.

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN c.gender = 'M' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(c.client_id) AS pct_male FROM client c JOIN district d ON c.district_id = d.district_id WHERE d.A3 = 'south Bohemia' AND CAST(d.A4 AS INTEGER) = (SELECT MAX(CAST(A4 AS INTEGER)) FROM district WHERE A3 = 'south Bohemia')
```

标准 SQL：

```sql
SELECT CAST(SUM(T1.gender = 'M') AS REAL) * 100 / COUNT(T1.client_id) FROM client AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id WHERE T2.A3 = 'south Bohemia' GROUP BY T2.A4 ORDER BY T2.A4 DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=118

- 数据库：`financial`
- 难度：`moderate`
- 问题：For loan amount less than USD100,000, what is the percentage of accounts that is still running with no issue.
- Evidence：Status = 'C' stands for running contract, ok so far; Percentage of accounts by condition = [(total(amount) & condition) / (total amount)] * 100.

预测 SQL：

```sql
SELECT SUM(CASE WHEN status = 'C' THEN amount ELSE 0 END) * 100.0 / SUM(amount) AS percentage FROM loan WHERE amount < 100000
```

标准 SQL：

```sql
SELECT CAST(SUM(status = 'C') AS REAL) * 100 / COUNT(account_id) FROM loan WHERE amount < 100000
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=120

- 数据库：`financial`
- 难度：`moderate`
- 问题：From Year 1995 to 2000, who are the accounts holders from 'east Bohemia'. State the account ID the frequency of statement issuance.
- Evidence：Accounts holder refers to the person who own this account.

预测 SQL：

```sql
SELECT c.client_id, a.account_id, a.frequency FROM client c JOIN disp d ON c.client_id = d.client_id JOIN account a ON d.account_id = a.account_id JOIN district di ON a.district_id = di.district_id WHERE di.A3 = 'east Bohemia' AND a.date >= '1995-01-01' AND a.date <= '2000-12-31' AND d.type = 'OWNER'
```

标准 SQL：

```sql
SELECT T1.account_id, T1.frequency FROM account AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id WHERE T2.A3 = 'east Bohemia' AND STRFTIME('%Y', T1.date) BETWEEN '1995' AND '2000'
```

- 预测执行：成功，364 行
- 标准执行：成功，364 行

### question_id=124

- 数据库：`financial`
- 难度：`simple`
- 问题：List the loan ID, district and average salary for loan with duration of 60 months.
- Evidence：A3 refers to regions; A11 refers to average salary

预测 SQL：

```sql
SELECT T1.loan_id, T3.A3, T3.A11 FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN district AS T3 ON T2.district_id = T3.district_id WHERE T1.duration = 60
```

标准 SQL：

```sql
SELECT T3.loan_id, T2.A2, T2.A11 FROM account AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id INNER JOIN loan AS T3 ON T1.account_id = T3.account_id WHERE T3.duration = 60
```

- 预测执行：成功，145 行
- 标准执行：成功，145 行

### question_id=125

- 数据库：`financial`
- 难度：`challenging`
- 问题：For loans contracts which are still running where client are in debt, list the district of the and the state the percentage unemployment rate increment from year 1995 to 1996.
- Evidence：Unemployment increment rate in percentage = [(unemployment rate 2016 - unemployment rate 2015) / unemployment rate 2015] * 100; unemployment rate 2015 appears in the A12; unemployment rate 2016 appears in the A13; Loan contracts which are still running where client are in debt can be presented as status = 'D'

预测 SQL：

```sql
SELECT DISTINCT d.A2, d.A3, ((d.A13 - d.A12) / d.A12) * 100 FROM loan l JOIN account a ON l.account_id = a.account_id JOIN district d ON a.district_id = d.district_id WHERE l.status = 'D'
```

标准 SQL：

```sql
SELECT CAST((T3.A13 - T3.A12) AS REAL) * 100 / T3.A12 FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN district AS T3 ON T2.district_id = T3.district_id WHERE T1.status = 'D'
```

- 预测执行：成功，30 行
- 标准执行：成功，45 行

### question_id=128

- 数据库：`financial`
- 难度：`moderate`
- 问题：List the top nine districts, by descending order, from the highest to the lowest, the number of female account holders.
- Evidence：A2 refers to districts; Female refers to gender = 'F'

预测 SQL：

```sql
SELECT d.A2, COUNT(DISTINCT c.client_id) as cnt FROM client c JOIN disp dp ON c.client_id = dp.client_id JOIN account a ON dp.account_id = a.account_id JOIN district d ON a.district_id = d.district_id WHERE c.gender = 'F' GROUP BY d.A2 ORDER BY cnt DESC LIMIT 9
```

标准 SQL：

```sql
SELECT T2.A2, COUNT(T1.client_id) FROM client AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id WHERE T1.gender = 'F' GROUP BY T2.district_id, T2.A2 ORDER BY COUNT(T1.client_id) DESC LIMIT 9
```

- 预测执行：成功，9 行
- 标准执行：成功，9 行

### question_id=129

- 数据库：`financial`
- 难度：`moderate`
- 问题：Which are the top ten withdrawals (non-credit card) by district names for the month of January 1996?
- Evidence：Non-credit card withdraws refers to type = 'VYDAJ'; January 1996 can be found by date LIKE '1996-01%' in the database; A2 means district names

预测 SQL：

```sql
SELECT d.A2 FROM trans t JOIN account a ON t.account_id = a.account_id JOIN district d ON a.district_id = d.district_id WHERE t.type = 'VYDAJ' AND t.date LIKE '1996-01%' GROUP BY d.A2 ORDER BY SUM(t.amount) DESC LIMIT 10
```

标准 SQL：

```sql
SELECT DISTINCT T1.A2 FROM district AS T1 INNER JOIN account AS T2 ON T1.district_id = T2.district_id INNER JOIN trans AS T3 ON T2.account_id = T3.account_id WHERE T3.type = 'VYDAJ' AND T3.date LIKE '1996-01%' ORDER BY A2 ASC LIMIT 10
```

- 预测执行：成功，10 行
- 标准执行：成功，10 行

### question_id=130

- 数据库：`financial`
- 难度：`moderate`
- 问题：How many of the account holders in South Bohemia still do not own credit cards?
- Evidence：A3 contains the region names; South Bohemia is one of region names.

预测 SQL：

```sql
SELECT COUNT(dp.disp_id) AS count FROM disp dp JOIN account a ON dp.account_id = a.account_id JOIN district d ON a.district_id = d.district_id WHERE d.A3 = 'south Bohemia' AND dp.type = 'OWNER' AND dp.disp_id NOT IN (SELECT ca.disp_id FROM card ca)
```

标准 SQL：

```sql
SELECT COUNT(T3.account_id) FROM district AS T1 INNER JOIN client AS T2 ON T1.district_id = T2.district_id INNER JOIN disp AS T3 ON T2.client_id = T3.client_id WHERE T1.A3 = 'south Bohemia' AND T3.type != 'OWNER'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=135

- 数据库：`financial`
- 难度：`moderate`
- 问题：After making a credit card withdrawal, how many account/s with monthly issuance has a negative balance?
- Evidence：Negative balance means balance < 0; Operation = 'VYBER KARTOU' stands for credit card withdraw. Frequency = 'POPLATEK MESICNE' stands for monthly issurance

预测 SQL：

```sql
SELECT COUNT(DISTINCT t.account_id) AS count FROM trans t JOIN account a ON t.account_id = a.account_id WHERE t.operation = 'VYBER KARTOU' AND t.balance < 0 AND a.frequency = 'POPLATEK MESICNE'
```

标准 SQL：

```sql
SELECT COUNT(T1.account_id) FROM trans AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id WHERE T1.balance < 0 AND T1.operation = 'VYBER KARTOU' AND T2.frequency = 'POPLATEK MESICNE'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=141

- 数据库：`financial`
- 难度：`simple`
- 问题：Which districts have transactions greater than USS$10,000 in 1997?
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT d.A2 FROM trans t JOIN account a ON t.account_id = a.account_id JOIN district d ON a.district_id = d.district_id WHERE t.date >= '1997-01-01' AND t.date < '1998-01-01' AND t.amount > 10000
```

标准 SQL：

```sql
SELECT T1.district_id FROM account AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id INNER JOIN trans AS T3 ON T1.account_id = T3.account_id WHERE STRFTIME('%Y', T3.date) = '1997' GROUP BY T1.district_id HAVING SUM(T3.amount) > 10000
```

- 预测执行：成功，77 行
- 标准执行：成功，77 行

### question_id=142

- 数据库：`financial`
- 难度：`simple`
- 问题：Which accounts placed orders for household payment in Pisek?
- Evidence：k_symbol = 'SIPO' refers to household payment

预测 SQL：

```sql
SELECT DISTINCT T1.account_id FROM "order" AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN district AS T3 ON T2.district_id = T3.district_id WHERE T1.k_symbol = 'SIPO' AND T3.A2 = 'Pisek'
```

标准 SQL：

```sql
SELECT DISTINCT T2.account_id FROM trans AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN district AS T3 ON T2.district_id = T3.district_id WHERE T1.k_symbol = 'SIPO' AND T3.A2 = 'Pisek'
```

- 预测执行：成功，33 行
- 标准执行：成功，32 行

### question_id=144

- 数据库：`financial`
- 难度：`moderate`
- 问题：How much is the average amount in credit card made by account holders in a month, in year 2021?
- Evidence：Operation = 'VYBER KARTOU' refers to credit card withdrawn

预测 SQL：

```sql
SELECT AVG(monthly_amount) AS avg_amount FROM (SELECT SUM(amount) AS monthly_amount FROM trans WHERE operation = 'VYBER KARTOU' AND CAST(strftime('%Y', date) AS INTEGER) = 2021 GROUP BY strftime('%Y-%m', date))
```

标准 SQL：

```sql
SELECT AVG(T4.amount) FROM card AS T1 INNER JOIN disp AS T2 ON T1.disp_id = T2.disp_id INNER JOIN account AS T3 ON T2.account_id = T3.account_id INNER JOIN trans AS T4 ON T3.account_id = T4.account_id WHERE STRFTIME('%Y', T4.date) = '1998' AND T4.operation = 'VYBER KARTOU'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=145

- 数据库：`financial`
- 难度：`moderate`
- 问题：Who are the account holder identification numbers whose who have transactions on the credit card with the amount is less than the average, in 1998?
- Evidence：Operation = 'VYBER KARTOU' refers to credit card withdrawal

预测 SQL：

```sql
SELECT DISTINCT d.client_id FROM trans t JOIN disp d ON t.account_id = d.account_id WHERE t.operation = 'VYBER KARTOU' AND strftime('%Y', t.date) = '1998' AND t.amount < (SELECT AVG(amount) FROM trans WHERE operation = 'VYBER KARTOU' AND strftime('%Y', date) = '1998')
```

标准 SQL：

```sql
SELECT T1.account_id FROM trans AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id WHERE STRFTIME('%Y', T1.date) = '1998' AND T1.operation = 'VYBER KARTOU' AND T1.amount < (SELECT AVG(amount) FROM trans WHERE STRFTIME('%Y', date) = '1998')
```

- 预测执行：成功，770 行
- 标准执行：成功，4484 行

### question_id=150

- 数据库：`financial`
- 难度：`moderate`
- 问题：How many accounts in North Bohemia has made a transaction with the partner's bank being AB?
- Evidence：A3 contains the region names; North Bohemia is a region.

预测 SQL：

```sql
SELECT COUNT(DISTINCT t.account_id) AS count FROM trans t JOIN account a ON t.account_id = a.account_id JOIN district d ON a.district_id = d.district_id WHERE d.A3 = 'north Bohemia' AND t.bank = 'AB'
```

标准 SQL：

```sql
SELECT COUNT(T2.account_id) FROM district AS T1 INNER JOIN account AS T2 ON T1.district_id = T2.district_id INNER JOIN trans AS T3 ON T2.account_id = T3.account_id WHERE T3.bank = 'AB' AND T1.A3 = 'north Bohemia'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=152

- 数据库：`financial`
- 难度：`moderate`
- 问题：What is the average number of crimes committed in 1995 in regions where the number exceeds 4000 and the region has accounts that are opened starting from the year 1997?
- Evidence：A3 refers to region names; A15 stands for the average number of crimes commited in 1995.

预测 SQL：

```sql
SELECT AVG(A15) FROM district WHERE A15 > 4000 AND district_id IN ( SELECT district_id FROM account WHERE date >= '1997-01-01' )
```

标准 SQL：

```sql
SELECT AVG(T1.A15) FROM district AS T1 INNER JOIN account AS T2 ON T1.district_id = T2.district_id WHERE STRFTIME('%Y', T2.date) >= '1997' AND T1.A15 > 4000
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=159

- 数据库：`financial`
- 难度：`simple`
- 问题：List all the withdrawals in cash transactions that the client with the id 3356 makes.
- Evidence：operation = 'VYBER' refers to withdrawal in cash

预测 SQL：

```sql
SELECT t.trans_id, t.account_id, t.date, t.type, t.operation, t.amount, t.balance, t.k_symbol, t.bank, t.account FROM trans t JOIN disp d ON t.account_id = d.account_id WHERE d.client_id = 3356 AND t.operation = 'VYBER'
```

标准 SQL：

```sql
SELECT T4.trans_id FROM client AS T1 INNER JOIN disp AS T2 ON T1.client_id = T2.client_id INNER JOIN account AS T3 ON T2.account_id = T3.account_id INNER JOIN trans AS T4 ON T3.account_id = T4.account_id WHERE T1.client_id = 3356 AND T4.operation = 'VYBER'
```

- 预测执行：成功，140 行
- 标准执行：成功，140 行

### question_id=165

- 数据库：`financial`
- 难度：`simple`
- 问题：Please list all the transactions made by accounts from district 5.
- Evidence：-

预测 SQL：

```sql
SELECT T1.trans_id, T1.account_id, T1.date, T1.type, T1.operation, T1.amount, T1.balance, T1.k_symbol, T1.bank, T1.account FROM trans AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id WHERE T2.district_id = 5
```

标准 SQL：

```sql
SELECT T3.trans_id FROM district AS T1 INNER JOIN account AS T2 ON T1.district_id = T2.district_id INNER JOIN trans AS T3 ON T2.account_id = T3.account_id WHERE T1.district_id = 5
```

- 预测执行：成功，15140 行
- 标准执行：成功，15140 行

### question_id=168

- 数据库：`financial`
- 难度：`moderate`
- 问题：What percentage of clients who opened their accounts in the district with an average salary of over 10000 are women?
- Evidence：Female refers to gender = 'F'; Woman and female are closed; Average salary can be found in A11

预测 SQL：

```sql
SELECT 100.0 * SUM(CASE WHEN c.gender = 'F' THEN 1 ELSE 0 END) / COUNT(*) AS percentage FROM client c JOIN disp dp ON c.client_id = dp.client_id JOIN account a ON dp.account_id = a.account_id JOIN district d ON a.district_id = d.district_id WHERE d.A11 > 10000
```

标准 SQL：

```sql
SELECT CAST(SUM(T2.gender = 'F') AS REAL) * 100 / COUNT(T2.client_id) FROM district AS T1 INNER JOIN client AS T2 ON T1.district_id = T2.district_id WHERE T1.A11 > 10000
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=169

- 数据库：`financial`
- 难度：`challenging`
- 问题：What was the growth rate of the total amount of loans across all accounts for a male client between 1996 and 1997?
- Evidence：Growth rate = (sum of amount_1997 - sum of amount_1996) / (sum of amount_1996) * 100%; Male refers to gender = 'M'

预测 SQL：

```sql
SELECT (SUM(CASE WHEN strftime('%Y', l.date) = '1997' THEN l.amount ELSE 0 END) - SUM(CASE WHEN strftime('%Y', l.date) = '1996' THEN l.amount ELSE 0 END)) * 100.0 / SUM(CASE WHEN strftime('%Y', l.date) = '1996' THEN l.amount ELSE 0 END) AS growth_rate FROM loan l JOIN disp d ON l.account_id = d.account_id JOIN client c ON d.client_id = c.client_id WHERE c.gender = 'M' AND strftime('%Y', l.date) IN ('1996', '1997')
```

标准 SQL：

```sql
SELECT CAST((SUM(CASE WHEN STRFTIME('%Y', T1.date) = '1997' THEN T1.amount ELSE 0 END) - SUM(CASE WHEN STRFTIME('%Y', T1.date) = '1996' THEN T1.amount ELSE 0 END)) AS REAL) * 100 / SUM(CASE WHEN STRFTIME('%Y', T1.date) = '1996' THEN T1.amount ELSE 0 END) FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN disp AS T3 ON T3.account_id = T2.account_id INNER JOIN client AS T4 ON T4.client_id = T3.client_id WHERE T4.gender = 'M' AND T3.type = 'OWNER'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=171

- 数据库：`financial`
- 难度：`moderate`
- 问题：What was the difference in the number of crimes committed in East and North Bohemia in 1996?
- Evidence：Difference in no. of committed crimes between 2 regions = Total no. of committed crimes in 1996 in north Bohemia - Total no. of committed crimes in 1996 in e ast Bohemia. A3 refers to region. Data about no. of committed crimes 1996 appears in A16

预测 SQL：

```sql
SELECT (SELECT SUM(A16) FROM district WHERE A3 = 'north Bohemia') - (SELECT SUM(A16) FROM district WHERE A3 = 'east Bohemia') AS difference
```

标准 SQL：

```sql
SELECT SUM(IIF(A3 = 'east Bohemia', A16, 0)) - SUM(IIF(A3 = 'north Bohemia', A16, 0)) FROM district
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=172

- 数据库：`financial`
- 难度：`simple`
- 问题：How many owner and disponent dispositions are there from account number 1 to account number 10?
- Evidence：-

预测 SQL：

```sql
SELECT COUNT(*) AS count FROM disp WHERE type IN ('OWNER', 'DISPONENT') AND account_id BETWEEN 1 AND 10
```

标准 SQL：

```sql
SELECT SUM(type = 'OWNER') , SUM(type = 'DISPONENT') FROM disp WHERE account_id BETWEEN 1 AND 10
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=174

- 数据库：`financial`
- 难度：`simple`
- 问题：What year was account owner number 130 born?
- Evidence：-

预测 SQL：

```sql
SELECT CAST(SUBSTR(T1.birth_date, 1, 4) AS INTEGER) AS birth_year FROM client AS T1 INNER JOIN disp AS T2 ON T1.client_id = T2.client_id WHERE T2.account_id = 130 AND T2.type = 'OWNER'
```

标准 SQL：

```sql
SELECT STRFTIME('%Y', T1.birth_date) FROM client AS T1 INNER JOIN disp AS T3 ON T1.client_id = T3.client_id INNER JOIN account AS T2 ON T3.account_id = T2.account_id WHERE T2.account_id = 130
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=180

- 数据库：`financial`
- 难度：`moderate`
- 问题：Please provide a list of clients who were born between 1983 and 1987 and whose account branch is in East Bohemia, along with their IDs.
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT c.client_id FROM client c INNER JOIN disp d ON c.client_id = d.client_id INNER JOIN account a ON d.account_id = a.account_id INNER JOIN district di ON a.district_id = di.district_id WHERE c.birth_date >= '1983-01-01' AND c.birth_date <= '1987-12-31' AND di.A3 = 'east Bohemia'
```

标准 SQL：

```sql
SELECT T1.client_id, T3.account_id FROM client AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id INNER JOIN disp AS T4 ON T1.client_id = T4.client_id INNER JOIN account AS T3 ON T2.district_id = T3.district_id and T4.account_id = T3.account_id WHERE T2.A3 = 'east Bohemia' AND STRFTIME('%Y', T1.birth_date) BETWEEN '1983' AND '1987'
```

- 预测执行：成功，3 行
- 标准执行：成功，3 行

### question_id=182

- 数据库：`financial`
- 难度：`moderate`
- 问题：How many male customers who were born between 1974 and 1976 have made a payment on their home in excess of $4000?
- Evidence：Man and male refers to gender = 'M'; 'SIPO' stands for household payment

预测 SQL：

```sql
SELECT COUNT(DISTINCT c.client_id) FROM client c JOIN disp d ON c.client_id = d.client_id JOIN account a ON d.account_id = a.account_id JOIN `order` o ON a.account_id = o.account_id WHERE c.gender = 'M' AND strftime('%Y', c.birth_date) BETWEEN '1974' AND '1976' AND o.k_symbol = 'SIPO' AND o.amount > 4000
```

标准 SQL：

```sql
SELECT COUNT(T1.account_id) FROM trans AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN disp AS T4 ON T2.account_id = T4.account_id INNER JOIN client AS T3 ON T4.client_id = T3.client_id WHERE STRFTIME('%Y', T3.birth_date) BETWEEN '1974' AND '1976' AND T3.gender = 'M' AND T1.amount > 4000 AND T1.k_symbol = 'SIPO'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=185

- 数据库：`financial`
- 难度：`moderate`
- 问题：What proportion of customers who have accounts at the Prague branch are female?
- Evidence：Female refers to gender = 'F'; Percentage of female clients in Prague branch = count[female clients with accounts in Prague branch / count(clients with accounts in Prague branch)] * 100%; A3 may contain information about Prague

预测 SQL：

```sql
SELECT CAST(COUNT(DISTINCT CASE WHEN c.gender = 'F' THEN c.client_id END) AS REAL) * 100.0 / COUNT(DISTINCT c.client_id) AS female_proportion FROM client c JOIN disp d ON c.client_id = d.client_id JOIN account a ON d.account_id = a.account_id JOIN district di ON a.district_id = di.district_id WHERE di.A3 = 'Prague'
```

标准 SQL：

```sql
SELECT CAST(SUM(T2.gender = 'F') AS REAL) / COUNT(T2.client_id) * 100 FROM district AS T1 INNER JOIN client AS T2 ON T1.district_id = T2.district_id WHERE T1.A3 = 'Prague'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=186

- 数据库：`financial`
- 难度：`moderate`
- 问题：What percentage of male clients request for weekly statements to be issued?
- Evidence：Percentage of male clients = [count(male clients who requested weekly statements / count(clients who requested weekly statements)] * 100%; Male means gender = 'M'; 'POPLATEK TYDNE' stands for weekly issuance

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN c.gender = 'M' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) AS percentage FROM client c JOIN disp d ON c.client_id = d.client_id JOIN account a ON d.account_id = a.account_id WHERE a.frequency = 'POPLATEK TYDNE'
```

标准 SQL：

```sql
SELECT CAST(SUM(T1.gender = 'M') AS REAL) * 100 / COUNT(T1.client_id) FROM client AS T1 INNER JOIN district AS T3 ON T1.district_id = T3.district_id INNER JOIN account AS T2 ON T2.district_id = T3.district_id INNER JOIN disp as T4 on T1.client_id = T4.client_id AND T2.account_id = T4.account_id WHERE T2.frequency = 'POPLATEK TYDNE'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=193

- 数据库：`financial`
- 难度：`moderate`
- 问题：List all ID and district for clients that can only have the right to issue permanent orders or apply for loans.
- Evidence：Only the owner accounts have the right to issue permanent orders or apply for loans

预测 SQL：

```sql
SELECT c.client_id, d.A2 AS district_name FROM client c JOIN disp dp ON c.client_id = dp.client_id JOIN district d ON c.district_id = d.district_id WHERE dp.type = 'OWNER'
```

标准 SQL：

```sql
SELECT T3.client_id, T2.district_id, T2.A2 FROM account AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id INNER JOIN disp AS T3 ON T1.account_id = T3.account_id WHERE T3.type = 'OWNER'
```

- 预测执行：成功，4500 行
- 标准执行：成功，4500 行

### question_id=197

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：Calculate the average number of oxygen atoms in single-bonded molecules.
- Evidence：single-bonded molecules refers to bond_type = '-' ; average number of oxygen atom = AVG(element = 'o')

预测 SQL：

```sql
SELECT AVG(a.element = 'o') FROM atom a WHERE a.molecule_id IN (SELECT molecule_id FROM bond WHERE bond_type = '-')
```

标准 SQL：

```sql
SELECT AVG(oxygen_count) FROM (SELECT T1.molecule_id, COUNT(T1.element) AS oxygen_count FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id  WHERE T2.bond_type = '-' AND T1.element = 'o'  GROUP BY T1.molecule_id) AS oxygen_counts
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=198

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：On average how many carcinogenic molecules are single bonded?
- Evidence：carcinogenic molecules refers to label = '+'; single-bonded refers to bond_type = '-'; average = DIVIDE(SUM(bond_type = '-'), COUNT(atom_id))

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN b.bond_type = '-' THEN 1 ELSE 0 END) AS REAL) / COUNT(c.atom_id) FROM connected AS c JOIN bond AS b ON c.bond_id = b.bond_id JOIN molecule AS m ON b.molecule_id = m.molecule_id WHERE m.label = '+'
```

标准 SQL：

```sql
SELECT AVG(single_bond_count) FROM (SELECT T3.molecule_id, COUNT(T1.bond_type) AS single_bond_count FROM bond AS T1  INNER JOIN atom AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN molecule AS T3 ON T3.molecule_id = T2.molecule_id WHERE T1.bond_type = '-' AND T3.label = '+' GROUP BY T3.molecule_id) AS subquery
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=207

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：What elements are in a double type bond?
- Evidence：double type bond refers to bond_type = '=';

预测 SQL：

```sql
SELECT DISTINCT a.element FROM atom a JOIN connected c ON a.atom_id = c.atom_id OR a.atom_id = c.atom_id2 JOIN bond b ON c.bond_id = b.bond_id WHERE b.bond_type = '='
```

标准 SQL：

```sql
SELECT DISTINCT T1.element FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN connected AS T3 ON T1.atom_id = T3.atom_id WHERE T2.bond_type = '='
```

- 预测执行：成功，5 行
- 标准执行：成功，14 行

### question_id=211

- 数据库：`toxicology`
- 难度：`simple`
- 问题：Indicate which atoms are connected in non-carcinogenic type molecules.
- Evidence：label = '-' means molecules are non-carcinogenic

预测 SQL：

```sql
SELECT c.atom_id, c.atom_id2 FROM connected c JOIN bond b ON c.bond_id = b.bond_id JOIN molecule m ON b.molecule_id = m.molecule_id WHERE m.label = '-'
```

标准 SQL：

```sql
SELECT DISTINCT T1.atom_id FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN connected AS T3 ON T1.atom_id = T3.atom_id WHERE T2.label = '-'
```

- 预测执行：成功，10882 行
- 标准执行：成功，5399 行

### question_id=214

- 数据库：`toxicology`
- 难度：`simple`
- 问题：What type of label is not on molecules with atoms with tin?
- Evidence：tin refers to element ! = 'sn'; label = '+' mean molecules are carcinogenic; label = '-' means molecules are non-carcinogenic

预测 SQL：

```sql
SELECT DISTINCT label FROM molecule WHERE label NOT IN (SELECT DISTINCT m.label FROM molecule m JOIN atom a ON m.molecule_id = a.molecule_id WHERE a.element = 'sn')
```

标准 SQL：

```sql
SELECT DISTINCT T2.label FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.element != 'sn'
```

- 预测执行：成功，1 行
- 标准执行：成功，2 行

### question_id=215

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：How many atoms with iodine and with sulfur type elements are there in single bond molecules?
- Evidence：with iodine element refer to element = 'i'; with sulfur element refers to element = 's'; single type bond refers to bond_type = '-'; Should consider the distinct atoms when counting;

预测 SQL：

```sql
SELECT COUNT(DISTINCT a.atom_id) FROM atom a WHERE a.element IN ('i', 's') AND a.molecule_id IN (SELECT b.molecule_id FROM bond b WHERE b.bond_type = '-')
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT CASE WHEN T1.element = 'i' THEN T1.atom_id ELSE NULL END) AS iodine_nums , COUNT(DISTINCT CASE WHEN T1.element = 's' THEN T1.atom_id ELSE NULL END) AS sulfur_nums FROM atom AS T1 INNER JOIN connected AS T2 ON T1.atom_id = T2.atom_id INNER JOIN bond AS T3 ON T2.bond_id = T3.bond_id WHERE T3.bond_type = '-'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=217

- 数据库：`toxicology`
- 难度：`simple`
- 问题：Identify all the atoms that are connected to the atoms of the TR181 molecule.
- Evidence：TR181 molecule refers to molecule_id = 'TR181'

预测 SQL：

```sql
SELECT DISTINCT c.atom_id2 FROM connected c JOIN atom a ON c.atom_id = a.atom_id WHERE a.molecule_id = 'TR181'
```

标准 SQL：

```sql
SELECT T2.atom_id, T2.atom_id2 FROM atom AS T1 INNER JOIN connected AS T2 ON T2.atom_id = T1.atom_id WHERE T1.molecule_id = 'TR181'
```

- 预测执行：成功，40 行
- 标准执行：成功，82 行

### question_id=218

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：What percentage of carcinogenic-type molecules does not contain fluorine?
- Evidence：label = '+' mean molecules are carcinogenic; contain fluorine refers to element = 'f'; percentage = DIVIDE(SUM(element = 'f') * 100, COUNT(molecule_id)) where label = '+'; Should consider the distinct atoms when counting;

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN has_f = 0 THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) as percentage FROM (SELECT m.molecule_id, MAX(CASE WHEN a.element = 'f' THEN 1 ELSE 0 END) as has_f FROM molecule m JOIN atom a ON m.molecule_id = a.molecule_id WHERE m.label = '+' GROUP BY m.molecule_id)
```

标准 SQL：

```sql
SELECT CAST(COUNT(DISTINCT CASE WHEN T1.element <> 'f' THEN T2.molecule_id ELSE NULL END) AS REAL) * 100 / COUNT(DISTINCT T2.molecule_id) FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id WHERE T2.label = '+'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=219

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：What is the percentage of carcinogenic molecules in triple type bonds?
- Evidence：label = '+' mean molecules are carcinogenic; triple bond refers to bond_type = '#'; percentage = DIVIDE(SUM(bond_type = '#') * 100, COUNT(bond_id)) as percent where label = '+'

预测 SQL：

```sql
SELECT SUM(CASE WHEN T1.bond_type = '#' THEN 1.0 ELSE 0.0 END) * 100.0 / COUNT(T1.bond_id) AS percent FROM bond AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id WHERE T2.label = '+'
```

标准 SQL：

```sql
SELECT CAST(COUNT(DISTINCT CASE WHEN T2.label = '+' THEN T2.molecule_id ELSE NULL END) AS REAL) * 100 / COUNT(DISTINCT T2.molecule_id) FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN bond AS T3 ON T2.molecule_id = T3.molecule_id WHERE T3.bond_type = '#'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=221

- 数据库：`toxicology`
- 难度：`simple`
- 问题：What are the atoms that are bonded in the molecule TR001 with the bond ID of TR001_2_6?
- Evidence：TR001 is the molecule id; TR001_2_6 is the bond id

预测 SQL：

```sql
SELECT atom_id, atom_id2 FROM connected WHERE bond_id = 'TR001_2_6'
```

标准 SQL：

```sql
SELECT SUBSTR(T.bond_id, 1, 7) AS atom_id1 , T.molecule_id || SUBSTR(T.bond_id, 8, 2) AS atom_id2 FROM bond AS T WHERE T.molecule_id = 'TR001' AND T.bond_id = 'TR001_2_6'
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=231

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：Which bond type accounted for the majority of the bonds found in molecule TR010 and state whether or not this molecule is carcinogenic?
- Evidence：TR010 is the molecule id; majority of the bond found refers to MAX(COUNT(bond_type)); 

预测 SQL：

```sql
SELECT bond.bond_type, molecule.label FROM bond JOIN molecule ON bond.molecule_id = molecule.molecule_id WHERE bond.molecule_id = 'TR010' GROUP BY bond.bond_type ORDER BY COUNT(bond.bond_type) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T.bond_type FROM ( SELECT T1.bond_type, COUNT(T1.molecule_id) FROM bond AS T1  WHERE T1.molecule_id = 'TR010' GROUP BY T1.bond_type ORDER BY COUNT(T1.molecule_id) DESC LIMIT 1 ) AS T
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=234

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：How many bonds which involved atom 12 does molecule TR009 have?
- Evidence：TR009 is the molecule id;  involved atom 12 refers to atom_id = 'TR009_12' or atom_id2 = 'TR009_12'

预测 SQL：

```sql
SELECT COUNT(*) FROM connected WHERE atom_id = 'TR009_12' OR atom_id2 = 'TR009_12'
```

标准 SQL：

```sql
SELECT COUNT(T2.bond_id) FROM bond AS T1 INNER JOIN connected AS T2 ON T1.bond_id = T2.bond_id WHERE T1.molecule_id = 'TR009' AND T2.atom_id = T1.molecule_id || '_1' AND T2.atom_id2 = T1.molecule_id || '_2'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=237

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：Which molecule does the atom TR001_10 belong to? Please state whether this molecule is carcinogenic or not.
- Evidence：TR001_10 is the atom id; label = '+' mean molecules are carcinogenic

预测 SQL：

```sql
SELECT T1.molecule_id, T1.label FROM molecule AS T1 INNER JOIN atom AS T2 ON T1.molecule_id = T2.molecule_id WHERE T2.atom_id = 'TR001_10'
```

标准 SQL：

```sql
SELECT T2.molecule_id , IIF(T2.label = '+', 'YES', 'NO') AS flag_carcinogenic FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.atom_id = 'TR001_10'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=239

- 数据库：`toxicology`
- 难度：`simple`
- 问题：How many connections does the atom 19 have?
- Evidence：connections refers to bond_id; atom 19 refers to atom_id like 'TR%_19';

预测 SQL：

```sql
SELECT COUNT(bond_id) FROM connected WHERE atom_id LIKE 'TR%_19' OR atom_id2 LIKE 'TR%_19'
```

标准 SQL：

```sql
SELECT COUNT(T.bond_id) FROM connected AS T WHERE SUBSTR(T.atom_id, -2) = '19'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=247

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：List all the elements of atoms that can not bond with any other atoms.
- Evidence： atoms cannot bond with other atoms means atom_id NOT in connected table;

预测 SQL：

```sql
SELECT DISTINCT element FROM atom WHERE atom_id NOT IN (SELECT atom_id FROM connected) AND atom_id NOT IN (SELECT atom_id2 FROM connected)
```

标准 SQL：

```sql
SELECT DISTINCT T.element FROM atom AS T WHERE T.element NOT IN ( SELECT DISTINCT T1.element FROM atom AS T1 INNER JOIN connected AS T2 ON T1.atom_id = T2.atom_id )
```

- 预测执行：成功，5 行
- 标准执行：成功，3 行

### question_id=248

- 数据库：`toxicology`
- 难度：`simple`
- 问题：What are the atoms of the triple bond with the molecule "TR041"?
- Evidence：TR041 is the molecule id; triple bond refers to bond_type = '#';

预测 SQL：

```sql
SELECT DISTINCT c.atom_id FROM bond b JOIN connected c ON b.bond_id = c.bond_id WHERE b.molecule_id = 'TR041' AND b.bond_type = '#' ORDER BY c.atom_id
```

标准 SQL：

```sql
SELECT T2.atom_id, T2.atom_id2 FROM atom AS T1 INNER JOIN connected AS T2 ON T1.atom_id = T2.atom_id INNER JOIN bond AS T3 ON T2.bond_id = T3.bond_id WHERE T3.bond_type = '#' AND T3.molecule_id = 'TR041'
```

- 预测执行：成功，4 行
- 标准执行：成功，4 行

### question_id=251

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：What is the least common element of all carcinogenic molecules?
- Evidence：label = '+' mean molecules are carcinogenic

预测 SQL：

```sql
SELECT a.element FROM atom a JOIN molecule m ON a.molecule_id = m.molecule_id WHERE m.label = '+' GROUP BY a.element ORDER BY COUNT(*) ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T.element FROM ( SELECT T2.element, COUNT(DISTINCT T2.molecule_id) FROM molecule AS T1 INNER JOIN atom AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.label = '+' GROUP BY T2.element ORDER BY COUNT(DISTINCT T2.molecule_id) LIMIT 1 ) t
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=252

- 数据库：`toxicology`
- 难度：`simple`
- 问题：What are the atoms that can bond with the atom that has the element lead?
- Evidence：atom that has the element lead refers to atom_id where element = 'pb'

预测 SQL：

```sql
SELECT DISTINCT CASE WHEN c.atom_id = a.atom_id THEN c.atom_id2 ELSE c.atom_id END AS atom_id FROM atom a JOIN connected c ON a.atom_id = c.atom_id OR a.atom_id = c.atom_id2 WHERE a.element = 'pb'
```

标准 SQL：

```sql
SELECT T2.atom_id, T2.atom_id2 FROM atom AS T1 INNER JOIN connected AS T2 ON T1.atom_id = T2.atom_id WHERE T1.element = 'pb'
```

- 预测执行：成功，4 行
- 标准执行：成功，4 行

### question_id=254

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：What percentage of bonds have the most common combination of atoms' elements?
- Evidence：DIVIDE(COUNT(bond_id), COUNT(atom_id where MAX(COUNT(atom_id)) ))

预测 SQL：

```sql
WITH bond_elements AS ( SELECT c.bond_id, MIN(a1.element, a2.element) AS e1, MAX(a1.element, a2.element) AS e2 FROM connected c JOIN atom a1 ON c.atom_id = a1.atom_id JOIN atom a2 ON c.atom_id2 = a2.atom_id WHERE c.atom_id < c.atom_id2 ), combo_counts AS ( SELECT e1, e2, COUNT(*) AS cnt FROM bond_elements GROUP BY e1, e2 ), max_combo AS ( SELECT MAX(cnt) AS max_cnt FROM combo_counts ) SELECT CAST((SELECT cnt FROM combo_counts WHERE cnt = (SELECT max_cnt FROM max_combo)) AS REAL) * 100.0 / (SELECT COUNT(*) FROM bond_elements) AS percentage
```

标准 SQL：

```sql
SELECT CAST((SELECT COUNT(T1.atom_id) FROM connected AS T1 INNER JOIN bond AS T2 ON T1.bond_id = T2.bond_id GROUP BY T2.bond_type ORDER BY COUNT(T2.bond_id) DESC LIMIT 1 ) AS REAL) * 100 / ( SELECT COUNT(atom_id) FROM connected )
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=259

- 数据库：`toxicology`
- 难度：`simple`
- 问题：How many elements are there for single bond molecules?
- Evidence：single bond refers to bond_type = '-';

预测 SQL：

```sql
SELECT COUNT(DISTINCT a.element) FROM atom a JOIN connected c ON a.atom_id = c.atom_id JOIN bond b ON c.bond_id = b.bond_id WHERE b.bond_type = '-'
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T.element) FROM ( SELECT DISTINCT T2.molecule_id, T1.element FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN bond AS T3 ON T2.molecule_id = T3.molecule_id WHERE T3.bond_type = '-' ) AS T
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=260

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：Calculate the total atoms with triple-bond molecules containing the element phosphorus or bromine.
- Evidence：triple bond refers to bond_type = '#'; phosphorus refers to element = 'p'; bromine refers to element = 'br'

预测 SQL：

```sql
SELECT COUNT(*) FROM atom WHERE molecule_id IN (SELECT molecule_id FROM bond WHERE bond_type = '#') AND molecule_id IN (SELECT molecule_id FROM atom WHERE element IN ('p', 'br'))
```

标准 SQL：

```sql
SELECT COUNT(T1.atom_id) FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN bond AS T3 ON T2.molecule_id = T3.molecule_id WHERE T3.bond_type = '#' AND T1.element IN ('p', 'br')
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=263

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：What is the composition of element chlorine in percentage among the single bond molecules?
- Evidence：element chlorine refers to element = 'cl'; single bond refers to bond_type = '-'; percentage = DIVIDE(SUM(element = 'cl'), COUNT(atom_id)) as percent where bond_type = '-'

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN a.element = 'cl' THEN 1 ELSE 0 END) AS REAL) / COUNT(c.atom_id) as percent FROM connected c JOIN bond b ON c.bond_id = b.bond_id JOIN atom a ON c.atom_id = a.atom_id WHERE b.bond_type = '-'
```

标准 SQL：

```sql
SELECT CAST(COUNT(CASE WHEN T.element = 'cl' THEN T.atom_id ELSE NULL END) AS REAL) * 100 / COUNT(T.atom_id) FROM ( SELECT T1.atom_id, T1.element FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN bond AS T3 ON T2.molecule_id = T3.molecule_id WHERE T3.bond_type = '-' ) AS T
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=267

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：List down the bond type for molecules from molecule id TR000 to TR050.
- Evidence：double bond refers to bond_type = ' = '; single bond refers to bond_type = '-'; triple bond refers to bond_type = '#';

预测 SQL：

```sql
SELECT bond_type FROM bond WHERE molecule_id BETWEEN 'TR000' AND 'TR050'
```

标准 SQL：

```sql
SELECT T2.molecule_id, T2.bond_type FROM molecule AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.molecule_id BETWEEN 'TR000' AND 'TR050'
```

- 预测执行：成功，1409 行
- 标准执行：成功，1153 行

### question_id=269

- 数据库：`toxicology`
- 难度：`simple`
- 问题：How many bond id have element iodine?
- Evidence：iodine refers to element = 'i'

预测 SQL：

```sql
SELECT COUNT(DISTINCT c.bond_id) FROM connected c JOIN atom a1 ON c.atom_id = a1.atom_id JOIN atom a2 ON c.atom_id2 = a2.atom_id WHERE a1.element = 'i' OR a2.element = 'i'
```

标准 SQL：

```sql
SELECT COUNT(T3.bond_id) FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN bond AS T3 ON T2.molecule_id = T3.molecule_id WHERE T1.element = 'i'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=271

- 数据库：`toxicology`
- 难度：`simple`
- 问题：Does bond id TR001_1_8 have both element of chlorine and carbon?
- Evidence：chlorine refers to element = 'cl'; carbon refers to element = 'c'

预测 SQL：

```sql
SELECT CASE WHEN (SELECT COUNT(DISTINCT a.element) FROM atom a WHERE a.atom_id IN (SELECT c.atom_id FROM connected c WHERE c.bond_id = 'TR001_1_8' UNION SELECT c.atom_id2 FROM connected c WHERE c.bond_id = 'TR001_1_8') AND a.element IN ('cl', 'c')) = 2 THEN 'yes' ELSE 'no' END AS answer
```

标准 SQL：

```sql
SELECT T2.bond_id, T2.atom_id2, T1.element AS flag_have_CaCl FROM atom AS T1 INNER JOIN connected AS T2 ON T2.atom_id = T1.atom_id WHERE T2.bond_id = 'TR001_1_8' AND (T1.element = 'c1' OR T1.element = 'c')
```

- 预测执行：成功，1 行
- 标准执行：成功，2 行

### question_id=281

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：Tally the toxicology element of the 4th atom of each molecule that was carcinogenic.
- Evidence：label = '+' means molecules are carcinogenic; 4th atom of each molecule refers to substr(atom_id, 7, 1) = '4'; 

预测 SQL：

```sql
SELECT count(T1.element) AS count FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id WHERE T2.label = '+' AND substr(T1.atom_id, 7, 1) = '4'
```

标准 SQL：

```sql
SELECT DISTINCT T1.element FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id WHERE T2.label = '+' AND SUBSTR(T1.atom_id, -1) = '4' AND LENGTH(T1.atom_id) = 7
```

- 预测执行：成功，1 行
- 标准执行：成功，8 行

### question_id=286

- 数据库：`toxicology`
- 难度：`simple`
- 问题：Among all chemical compounds identified in the database, what percent of compounds form a triple-bond.
- Evidence：triple bond refers to bond_type = '#';

预测 SQL：

```sql
SELECT (SELECT CAST(COUNT(DISTINCT molecule_id) AS REAL) FROM bond WHERE bond_type = '#') * 100.0 / (SELECT COUNT(DISTINCT molecule_id) FROM molecule) AS percent
```

标准 SQL：

```sql
SELECT CAST(COUNT(CASE WHEN T.bond_type = '#' THEN T.bond_id ELSE NULL END) AS REAL) * 100 / COUNT(T.bond_id) FROM bond AS T
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=296

- 数据库：`toxicology`
- 难度：`simple`
- 问题：Indicate the molecule id is belonging to the TR000_1_2 bond that has the first atom named TR000_1.
- Evidence：-

预测 SQL：

```sql
SELECT bond.molecule_id FROM bond JOIN connected ON bond.bond_id = connected.bond_id WHERE bond.bond_id = 'TR000_1_2' AND connected.atom_id = 'TR000_1'
```

标准 SQL：

```sql
SELECT T2.molecule_id, T2.bond_id, T1.atom_id FROM connected AS T1 INNER JOIN bond AS T2 ON T1.bond_id = T2.bond_id WHERE T1.atom_id = 'TR000_1' AND T2.bond_id = 'TR000_1_2'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=309

- 数据库：`toxicology`
- 难度：`simple`
- 问题：List out the atom id that belongs to the TR346 molecule and how many bond type can be created by this molecule?
- Evidence：-

预测 SQL：

```sql
SELECT a.atom_id, (SELECT COUNT(DISTINCT bond_type) FROM bond WHERE molecule_id = 'TR346') AS bond_type_count FROM atom a WHERE a.molecule_id = 'TR346'
```

标准 SQL：

```sql
SELECT T1.atom_id, COUNT(DISTINCT T2.bond_type),T1.molecule_id FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.molecule_id = 'TR000' GROUP BY T1.atom_id, T2.bond_type
```

- 预测执行：成功，8 行
- 标准执行：成功，5 行

### question_id=310

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：How many molecules have a double bond type and among these molecule, how many are labeled as carcinogenic compound?
- Evidence：double bond refers to bond_type = ' = '; label = '+' mean molecules are carcinogenic;

预测 SQL：

```sql
SELECT COUNT(DISTINCT b.molecule_id) AS total_double_bond_molecules, COUNT(DISTINCT CASE WHEN m.label = '+' THEN b.molecule_id END) AS carcinogenic_count FROM bond b JOIN molecule m ON b.molecule_id = m.molecule_id WHERE b.bond_type = '='
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T2.molecule_id), SUM(CASE WHEN T2.label = '+' THEN 1 ELSE 0 END) FROM bond AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.bond_type = '='
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=311

- 数据库：`toxicology`
- 难度：`simple`
- 问题：How many molecules without sulphur element is not having double bond?
- Evidence：double bond refers to bond_type = ' = '; bond_type ! = ' = '; sulphur refers to element = 's'

预测 SQL：

```sql
SELECT COUNT(*) FROM molecule WHERE molecule_id NOT IN (SELECT molecule_id FROM atom WHERE element = 's') AND molecule_id NOT IN (SELECT molecule_id FROM bond WHERE bond_type = '=')
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.molecule_id) FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.element <> 's' AND T2.bond_type <> '='
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=317

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：Calculate the percentage of carcinogenic molecules which contain the Chlorine element.
- Evidence：label = '+' mean molecules are carcinogenic; percentage = DIVIDE(SUM(label = '+' and element = 'cl'), COUNT(molecule_id)) as percentage

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN has_cl = 1 THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) AS percentage FROM (SELECT m.molecule_id, MAX(CASE WHEN a.element = 'cl' THEN 1 ELSE 0 END) AS has_cl FROM molecule m JOIN atom a ON m.molecule_id = a.molecule_id WHERE m.label = '+' GROUP BY m.molecule_id)
```

标准 SQL：

```sql
SELECT COUNT(CASE WHEN T2.label = '+' AND T1.element = 'cl' THEN T2.molecule_id ELSE NULL END) * 100 / COUNT(T2.molecule_id) FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=319

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：How many elements are contained in bond_id TR001_3_4?
- Evidence：element = 'cl' means Chlorine; element = 'c' means Carbon; element = 'h' means Hydrogen; element = 'o' means Oxygen, element = 's' means Sulfur; element = 'n' means Nitrogen, element = 'p' means Phosphorus, element = 'na' means Sodium, element = 'br' means Bromine, element = 'f' means Fluorine; element = 'i' means Iodine; element = 'sn' means Tin; element = 'pb' means Lead; element = 'te' means Tellurium; element = 'ca' means Calcium

预测 SQL：

```sql
SELECT COUNT(DISTINCT atom_id) AS count FROM connected WHERE bond_id = 'TR001_3_4'
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.element) FROM atom AS T1 INNER JOIN connected AS T2 ON T1.atom_id = T2.atom_id WHERE T2.bond_id = 'TR001_3_4'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=326

- 数据库：`toxicology`
- 难度：`simple`
- 问题：Which molecule consisted of Sulphur atom with double bond?
- Evidence：sulphur refers to element - 's'; double bond refers to bond_type = ' = ';

预测 SQL：

```sql
SELECT DISTINCT a.molecule_id FROM atom a JOIN connected c ON a.atom_id = c.atom_id OR a.atom_id = c.atom_id2 JOIN bond b ON c.bond_id = b.bond_id WHERE a.element = 's' AND b.bond_type = '='
```

标准 SQL：

```sql
SELECT DISTINCT T1.molecule_id FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.element = 's' AND T2.bond_type = '='
```

- 预测执行：成功，47 行
- 标准执行：成功，68 行

### question_id=328

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：List all the elements with double bond, consisted in molecule TR024.
- Evidence：double bond refers to bond_type = '='; element = 'cl' means Chlorine; element = 'c' means Carbon; element = 'h' means Hydrogen; element = 'o' means Oxygen, element = 's' means Sulfur; element = 'n' means Nitrogen, element = 'p' means Phosphorus, element = 'na' means Sodium, element = 'br' means Bromine, element = 'f' means Fluorine; element = 'i' means Iodine; element = 'sn' means Tin; element = 'pb' means Lead; element = 'te' means Tellurium; element = 'ca' means Calcium

预测 SQL：

```sql
SELECT DISTINCT a.element FROM bond b JOIN connected c ON b.bond_id = c.bond_id JOIN atom a ON (a.atom_id = c.atom_id OR a.atom_id = c.atom_id2) WHERE b.molecule_id = 'TR024' AND b.bond_type = '='
```

标准 SQL：

```sql
SELECT T1.element FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.molecule_id = 'TR024' AND T2.bond_type = '='
```

- 预测执行：成功，2 行
- 标准执行：成功，76 行

### question_id=330

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：Calculate the percentage of carcinogenic molecules with triple bonded Hidrogen atoms.
- Evidence：hydrogen refers to element = 'h'; label = '+' mean molecules are carcinogenic; triple bond refers to bond_type = '#'; percentage = DIVIDE(SUM(label = '+'), COUNT(molecule_id)) * 100.0 where element = 'h' AND bond_type = '#';

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN label = '+' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(molecule_id) AS percentage FROM (SELECT DISTINCT m.molecule_id, m.label FROM molecule m JOIN atom a ON a.molecule_id = m.molecule_id JOIN bond b ON b.molecule_id = m.molecule_id WHERE a.element = 'h' AND b.bond_type = '#')
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T1.label = '+' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(DISTINCT T1.molecule_id) FROM molecule AS T1 INNER JOIN atom AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN bond AS T3 ON T1.molecule_id = T3.molecule_id WHERE T3.bond_type = '#' AND T2.element = 'h'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=335

- 数据库：`toxicology`
- 难度：`simple`
- 问题：What is the total number of molecules with double bonded oxygen?
- Evidence：oxygen refers to element = 'o'; double bond refers to bond_type = ' = ';

预测 SQL：

```sql
SELECT COUNT(DISTINCT a.molecule_id)
FROM atom a
JOIN connected c ON (a.atom_id = c.atom_id OR a.atom_id = c.atom_id2)
JOIN bond b ON c.bond_id = b.bond_id
WHERE a.element = 'o' AND b.bond_type = '='
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.molecule_id) FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id WHERE T2.bond_type = '=' AND T1.element = 'o'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=337

- 数据库：`toxicology`
- 难度：`challenging`
- 问题：List the element and bond type included in the molecule with molecule ID of TR002.
- Evidence：TR002 is the molecule id

预测 SQL：

```sql
SELECT DISTINCT a.element, b.bond_type FROM atom a JOIN connected c ON a.atom_id = c.atom_id JOIN bond b ON c.bond_id = b.bond_id WHERE a.molecule_id = 'TR002'
```

标准 SQL：

```sql
SELECT DISTINCT T1.element, T2.bond_type FROM atom AS T1 INNER JOIN bond AS T2 ON T1.molecule_id = T2.molecule_id WHERE T1.molecule_id = 'TR002'
```

- 预测执行：成功，4 行
- 标准执行：成功，6 行

### question_id=338

- 数据库：`toxicology`
- 难度：`moderate`
- 问题：What is the atom ID of double bonded carbon in TR012 molecule?
- Evidence：carbon refers to element = 'c'; double bond refers to bond_type = ' = ';

预测 SQL：

```sql
SELECT DISTINCT a.atom_id FROM atom a JOIN connected c ON a.atom_id = c.atom_id OR a.atom_id = c.atom_id2 JOIN bond b ON c.bond_id = b.bond_id WHERE a.molecule_id = 'TR012' AND a.element = 'c' AND b.bond_type = '='
```

标准 SQL：

```sql
SELECT T1.atom_id FROM atom AS T1 INNER JOIN molecule AS T2 ON T1.molecule_id = T2.molecule_id INNER JOIN bond AS T3 ON T2.molecule_id = T3.molecule_id WHERE T2.molecule_id = 'TR012' AND T3.bond_type = '=' AND T1.element = 'c'
```

- 预测执行：成功，2 行
- 标准执行：成功，12 行

### question_id=340

- 数据库：`card_games`
- 难度：`simple`
- 问题：Which are the cards that have incredibly powerful foils.
- Evidence：incredibly poweful foils refers to cardKingdomFoilId is not null AND cardKingdomId is not null

预测 SQL：

```sql
SELECT name FROM cards WHERE cardKingdomFoilId IS NOT NULL AND cardKingdomId IS NOT NULL
```

标准 SQL：

```sql
SELECT id FROM cards WHERE cardKingdomFoilId IS NOT NULL AND cardKingdomId IS NOT NULL
```

- 预测执行：成功，25061 行
- 标准执行：成功，25061 行

### question_id=341

- 数据库：`card_games`
- 难度：`simple`
- 问题：What are the borderless cards available without powerful foils?
- Evidence：borderless' refers to borderColor; poweful foils refers to cardKingdomFoilId paired with cardKingdomId AND cardKingdomId is not null

预测 SQL：

```sql
SELECT name FROM cards WHERE borderColor = 'borderless' AND (cardKingdomFoilId IS NULL OR cardKingdomId IS NULL)
```

标准 SQL：

```sql
SELECT id FROM cards WHERE borderColor = 'borderless' AND (cardKingdomId IS NULL OR cardKingdomId IS NULL)
```

- 预测执行：成功，72 行
- 标准执行：成功，67 行

### question_id=342

- 数据库：`card_games`
- 难度：`simple`
- 问题：List the card names with value that cost more converted mana for the face.
- Evidence：more converted mana for the face refers to Max(faceConvertedManaCost);

预测 SQL：

```sql
SELECT DISTINCT name FROM cards WHERE faceConvertedManaCost = (SELECT MAX(faceConvertedManaCost) FROM cards)
```

标准 SQL：

```sql
SELECT name FROM cards ORDER BY faceConvertedManaCost LIMIT 1
```

- 预测执行：成功，6 行
- 标准执行：成功，1 行

### question_id=343

- 数据库：`card_games`
- 难度：`simple`
- 问题：Name all cards with 2015 frame style ranking below 100 on EDHRec.
- Evidence：below 100 on EDHRec refers to EDHRec <100; with 2015 frame style refers to frameVersion = 2015;

预测 SQL：

```sql
SELECT name FROM cards WHERE frameVersion = '2015' AND edhrecRank < 100
```

标准 SQL：

```sql
SELECT id FROM cards WHERE edhrecRank < 100 AND frameVersion = 2015
```

- 预测执行：成功，654 行
- 标准执行：成功，654 行

### question_id=344

- 数据库：`card_games`
- 难度：`moderate`
- 问题：List all the mythic rarity print cards banned in gladiator format.
- Evidence：mythic rarity printing refers to rarity = 'mythic'; card banned refers to status = 'Banned'; in gladiator format refers to format = 'gladiator';

预测 SQL：

```sql
SELECT DISTINCT T1.name FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T1.rarity = 'mythic' AND T2.status = 'Banned' AND T2.format = 'gladiator'
```

标准 SQL：

```sql
SELECT DISTINCT T1.id FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T2.format = 'gladiator' AND T2.status = 'Banned' AND T1.rarity = 'mythic'
```

- 预测执行：成功，2 行
- 标准执行：成功，5 行

### question_id=347

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Find all cards illustrated by Stephen Daniel and describe the text of the ruling of these cards. State if these cards have missing or degraded properties and values.
- Evidence：cards have missing or degraded properties and value refers to hasContentWarning = 1; 'Stephen Daniele' is artist; Find all cards refers to return card id

预测 SQL：

```sql
SELECT T1.id, T2.text, T1.hasContentWarning FROM cards AS T1 LEFT JOIN rulings AS T2 ON T1.uuid = T2.uuid WHERE T1.artist = 'Stephen Daniele'
```

标准 SQL：

```sql
SELECT T1.id, T2.text, T1.hasContentWarning FROM cards AS T1 INNER JOIN rulings AS T2 ON T1.uuid = T2.uuid WHERE T1.artist = 'Stephen Daniele'
```

- 预测执行：成功，76 行
- 标准执行：成功，23 行

### question_id=349

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Name the card and artist with the most ruling information. Also state if the card is a promotional printing.
- Evidence：with the most ruling information refers to Max(count(rulings.uuid)); the card is the promotional printing refers to isPromo = 1;

预测 SQL：

```sql
SELECT c.name, c.artist, c.isPromo FROM cards c JOIN rulings r ON c.uuid = r.uuid GROUP BY c.uuid ORDER BY COUNT(r.uuid) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.name, T1.artist, T1.isPromo FROM cards AS T1 INNER JOIN rulings AS T2 ON T1.uuid = T2.uuid WHERE T1.isPromo = 1 AND T1.artist = (SELECT artist FROM cards WHERE isPromo = 1 GROUP BY artist HAVING COUNT(DISTINCT uuid) = (SELECT MAX(count_uuid) FROM ( SELECT COUNT(DISTINCT uuid) AS count_uuid FROM cards WHERE isPromo = 1 GROUP BY artist ))) LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=352

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Calculate the percentage of the cards availabe in Chinese Simplified.
- Evidence：Chinese Simplified' is the language; percentage = Divide(Sum(id where language = 'Chinese Simplified'), Count(id)) *100

预测 SQL：

```sql
SELECT 100.0 * SUM(CASE WHEN language = 'Chinese Simplified' THEN 1 ELSE 0 END) / COUNT(id) AS percentage FROM foreign_data
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.language = 'Chinese Simplified' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(T1.id) FROM cards AS T1 INNER JOIN foreign_data AS T2 ON T1.uuid = T2.uuid
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=354

- 数据库：`card_games`
- 难度：`simple`
- 问题：How many types of cards does the artist Aaron Boyd illustrated about card art?
- Evidence：Aaron Boyd' is artist;

预测 SQL：

```sql
SELECT COUNT(DISTINCT types) FROM cards WHERE artist = 'Aaron Boyd'
```

标准 SQL：

```sql
SELECT COUNT(type) FROM cards WHERE artist = 'Aaron Boyd'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=357

- 数据库：`card_games`
- 难度：`simple`
- 问题：What type of promotion is of card 'Duress'?
- Evidence：card Duress refers to name = 'Duress'; type of promotion refers to promoTypes;

预测 SQL：

```sql
SELECT promoTypes FROM cards WHERE name = 'Duress'
```

标准 SQL：

```sql
SELECT promoTypes FROM cards WHERE name = 'Duress' AND promoTypes IS NOT NULL
```

- 预测执行：成功，29 行
- 标准执行：成功，4 行

### question_id=359

- 数据库：`card_games`
- 难度：`simple`
- 问题：What is the type of the card "Ancestor's Chosen" as originally printed?
- Evidence：Ancestor's Chosen' is the name of card; type of the card as originally printed refers to originaltype;

预测 SQL：

```sql
SELECT originalType FROM cards WHERE name = 'Ancestor''s Chosen' AND isReprint = 0
```

标准 SQL：

```sql
SELECT originalType FROM cards WHERE name = 'Ancestor''s Chosen' AND originalType IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，3 行

### question_id=360

- 数据库：`card_games`
- 难度：`moderate`
- 问题：cards are not directly linked to language but through table 'set'. you need to add set in covered table & rephrase your question What are the languages available for the set that card 'Angel of Mercy' is in?
- Evidence：Angel of Mercy' is the name of card;

预测 SQL：

```sql
SELECT DISTINCT st.language FROM cards c JOIN set_translations st ON c.setCode = st.setCode WHERE c.name = 'Angel of Mercy'
```

标准 SQL：

```sql
SELECT language FROM set_translations WHERE id IN ( SELECT id FROM cards WHERE name = 'Angel of Mercy' )
```

- 预测执行：成功，10 行
- 标准执行：成功，2 行

### question_id=363

- 数据库：`card_games`
- 难度：`simple`
- 问题：How many cards of legalities whose status is restricted are found in a starter deck?
- Evidence：restricted refers to status = 'restricted'; found in the starter deck refers to isStarter = 1;

预测 SQL：

```sql
SELECT COUNT(T1.id) AS count FROM legalities AS T1 INNER JOIN cards AS T2 ON T1.uuid = T2.uuid WHERE T1.status = 'Restricted' AND T2.isStarter = 1
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.id) FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T2.status = 'Restricted' AND T1.isStarter = 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=371

- 数据库：`card_games`
- 难度：`challenging`
- 问题：What is the percentage of cards whose language is French among the Story Spotlight cards?
- Evidence：Story Spotlight card refers to isStorySpotlight = 1; French is the language; Percentage = Divide(Count(id) where language = 'French' and isStorySpotlight = 1, Count(id) where isStorySpotlight = 1)*100

预测 SQL：

```sql
SELECT CAST((SELECT COUNT(DISTINCT T1.id) FROM cards T1 INNER JOIN foreign_data T2 ON T1.uuid = T2.uuid WHERE T1.isStorySpotlight = 1 AND T2.language = 'French') AS REAL) * 100.0 / (SELECT COUNT(id) FROM cards WHERE isStorySpotlight = 1) AS percentage
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.language = 'French' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(T1.id) FROM cards AS T1 INNER JOIN foreign_data AS T2 ON T1.uuid = T2.uuid WHERE T1.isStorySpotlight = 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=376

- 数据库：`card_games`
- 难度：`simple`
- 问题：What are the card layout of cards with keyword of flying?
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT layout FROM cards WHERE keywords LIKE '%Flying%'
```

标准 SQL：

```sql
SELECT layout FROM cards WHERE keywords = 'Flying'
```

- 预测执行：成功，9 行
- 标准执行：成功，3088 行

### question_id=384

- 数据库：`card_games`
- 难度：`simple`
- 问题：List down the uuid for legacy cards and the foreign language of these cards.
- Evidence：legacy card refers to format = 'legacy'; foreign language refers to language in foreign_data

预测 SQL：

```sql
-- EMPTY SQL --
```

标准 SQL：

```sql
SELECT T1.uuid, T3.language FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid INNER JOIN foreign_data AS T3 ON T1.uuid = T3.uuid WHERE T2.format = 'legacy'
```

- 预测执行：`EMPTY_SQL`
- 标准执行：成功，228765 行

### question_id=386

- 数据库：`card_games`
- 难度：`simple`
- 问题：How many cards are having future frame version and what are the legality status of these cards?
- Evidence：future frame version refers to frameVersion = 'future'; legility status refers to status = 'legal';

预测 SQL：

```sql
SELECT count(T1.uuid), T2.status FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T1.frameVersion = 'future' GROUP BY T2.status
```

标准 SQL：

```sql
SELECT COUNT(T1.id) FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T1.frameVersion = 'future'
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=387

- 数据库：`card_games`
- 难度：`simple`
- 问题：What are the cards for set OGW? State the colour for these cards.
- Evidence：set OGW refers to setCode = 'OGW';

预测 SQL：

```sql
SELECT name, colors FROM cards WHERE setCode = 'OGW'
```

标准 SQL：

```sql
SELECT id, colors FROM cards WHERE id IN ( SELECT id FROM set_translations WHERE setCode = 'OGW' )
```

- 预测执行：成功，187 行
- 标准执行：成功，10 行

### question_id=388

- 数据库：`card_games`
- 难度：`simple`
- 问题：What are the cards in set 10E with converted mana of 5 have translation and what are the languages?
- Evidence：set 10E refers to setCode = '10E'; converted mana of 5 refers to convertedManaCost = 5;

预测 SQL：

```sql
SELECT c.name, f.language FROM cards c JOIN foreign_data f ON c.uuid = f.uuid WHERE c.setCode = '10E' AND c.convertedManaCost = 5
```

标准 SQL：

```sql
SELECT id, language FROM set_translations WHERE id = ( SELECT id FROM cards WHERE convertedManaCost = 5 ) AND setCode = '10E'
```

- 预测执行：成功，312 行
- 标准执行：成功，1 行

### question_id=389

- 数据库：`card_games`
- 难度：`simple`
- 问题：List down the name of cards with original types of Creature - Elf and the date of rulings for these cards.
- Evidence：Creature - Elf is the originalType;

预测 SQL：

```sql
SELECT c.name, r.date FROM cards c JOIN rulings r ON c.uuid = r.uuid WHERE c.originalType = 'Creature - Elf'
```

标准 SQL：

```sql
SELECT T1.id, T2.date FROM cards AS T1 INNER JOIN rulings AS T2 ON T1.uuid = T2.uuid WHERE T1.originalType = 'Creature - Elf'
```

- 预测执行：成功，49 行
- 标准执行：成功，49 行

### question_id=392

- 数据库：`card_games`
- 难度：`simple`
- 问题：Pick 3 cards with rarity of uncommon, list down name these cards according to ascending order of it's ruling date.
- Evidence：uncommon refers to rarity = 'uncommon';

预测 SQL：

```sql
SELECT c.name FROM cards c JOIN rulings r ON c.uuid = r.uuid WHERE c.rarity = 'uncommon' GROUP BY c.name ORDER BY MIN(r.date) ASC LIMIT 3
```

标准 SQL：

```sql
SELECT DISTINCT T1.name FROM cards AS T1 INNER JOIN rulings AS T2 ON T1.uuid = T2.uuid WHERE T1.rarity = 'uncommon' ORDER BY T2.date ASC LIMIT 3
```

- 预测执行：成功，3 行
- 标准执行：成功，3 行

### question_id=398

- 数据库：`card_games`
- 难度：`simple`
- 问题：What is the  unconverted mana do all the cards created by Rob Alexander cost in total?
- Evidence：unconverted mana refer to manaCost; Rob Alexander refer to artist

预测 SQL：

```sql
SELECT SUM(convertedManaCost) AS total_mana_cost FROM cards WHERE artist = 'Rob Alexander'
```

标准 SQL：

```sql
SELECT manaCost FROM cards WHERE artist = 'Rob Alexander'
```

- 预测执行：成功，1 行
- 标准执行：成功，565 行

### question_id=399

- 数据库：`card_games`
- 难度：`simple`
- 问题：Lists all types of cards available in arena.
- Evidence：all types refer to subtypes and supertypes  availble in arena refers to availability = 'arena'

预测 SQL：

```sql
WITH RECURSIVE all_vals AS ( SELECT subtypes AS val FROM cards WHERE availability = 'arena' UNION ALL SELECT supertypes AS val FROM cards WHERE availability = 'arena' ), split_types(type_val, rest) AS ( SELECT CASE WHEN instr(val, ',') > 0 THEN substr(val, 1, instr(val, ',') - 1) ELSE val END, CASE WHEN instr(val, ',') > 0 THEN substr(val, instr(val, ',') + 1) ELSE '' END FROM all_vals WHERE val != '' UNION ALL SELECT CASE WHEN instr(rest, ',') > 0 THEN substr(rest, 1, instr(rest, ',') - 1) ELSE rest END, CASE WHEN instr(rest, ',') > 0 THEN substr(rest, instr(rest, ',') + 1) ELSE '' END FROM split_types WHERE rest != '' ) SELECT DISTINCT type_val FROM split_types WHERE type_val != '' ORDER BY type_val
```

标准 SQL：

```sql
SELECT DISTINCT subtypes, supertypes FROM cards WHERE availability = 'arena' AND subtypes IS NOT NULL AND supertypes IS NOT NULL
```

- 预测执行：成功，125 行
- 标准执行：成功，46 行

### question_id=400

- 数据库：`card_games`
- 难度：`simple`
- 问题：Lists the set code of all cards translated into Spanish.
- Evidence：Spanish refer to language; set code refers to setCode

预测 SQL：

```sql
SELECT DISTINCT T1.setCode FROM cards AS T1 INNER JOIN foreign_data AS T2 ON T1.uuid = T2.uuid WHERE T2.language = 'Spanish'
```

标准 SQL：

```sql
SELECT setCode FROM set_translations WHERE language = 'Spanish'
```

- 预测执行：成功，131 行
- 标准执行：成功，121 行

### question_id=402

- 数据库：`card_games`
- 难度：`moderate`
- 问题：What is the percentage of Story Spotlight cards that do not have a text box? List them by their ID.
- Evidence：Story Spotlight cards that do not have a text box refers to isStorylight = 1 and isTextless = 0; Percentage = DIVIDE(SUM(count(id) where isStorylight = 1 AND isTextless = 0 ), SUM(count(id))) * 100

预测 SQL：

```sql
SELECT CAST((SELECT COUNT(*) FROM cards WHERE isStorySpotlight = 1 AND isTextless = 0) AS REAL) * 100.0 / (SELECT COUNT(*) FROM cards) AS percentage, id FROM cards WHERE isStorySpotlight = 1 AND isTextless = 0 ORDER BY id
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN isTextless = 0 THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(id) FROM cards WHERE isStorySpotlight = 1
```

- 预测执行：成功，104 行
- 标准执行：成功，1 行

### question_id=403

- 数据库：`card_games`
- 难度：`simple`
- 问题：Calculate the percentage of cards in Spanish. List them by name.
- Evidence：Spanish refer to language; Percentage refer to DIVIDE(SUM(ID where language = 'Spanish'), COUNT(id))*100

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.language = 'Spanish' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(T2.id), T1.name FROM cards AS T1 JOIN foreign_data AS T2 ON T1.uuid = T2.uuid GROUP BY T1.name
```

标准 SQL：

```sql
SELECT ( SELECT CAST(SUM(CASE WHEN language = 'Spanish' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(*) FROM foreign_data ), name FROM foreign_data WHERE language = 'Spanish'
```

- 预测执行：成功，20288 行
- 标准执行：成功，28639 行

### question_id=406

- 数据库：`card_games`
- 难度：`simple`
- 问题：Lists by ID all Creature-type cards with legal status.
- Evidence：legal status refer to status = 'legal'; Goblin-type cards refer to types = 'Creature';

预测 SQL：

```sql
SELECT DISTINCT c.id FROM cards c INNER JOIN legalities l ON c.uuid = l.uuid WHERE c.types = 'Creature' AND l.status = 'Legal' ORDER BY c.id
```

标准 SQL：

```sql
SELECT T1.id FROM cards AS T1 INNER JOIN rulings AS T2 ON T1.uuid = T2.uuid INNER JOIN legalities AS T3 ON T1.uuid = T3.uuid WHERE T3.status = 'Legal' AND T1.types = 'Creature'
```

- 预测执行：成功，23894 行
- 标准执行：成功，278230 行

### question_id=408

- 数据库：`card_games`
- 难度：`moderate`
- 问题：How many unknown power cards contain info about the triggered ability
- Evidence：unknown power cards refers to power is null or power = '*';contain info about the triggered ability refers to text contains 'triggered ability'

预测 SQL：

```sql
SELECT COUNT(*) FROM cards WHERE (power IS NULL OR power = '*') AND text LIKE '%triggered ability%'
```

标准 SQL：

```sql
SELECT T2.text FROM cards AS T1 INNER JOIN rulings AS T2 ON T1.uuid = T2.uuid WHERE (T1.power IS NULL OR T1.power = '*') AND T2.text LIKE '%triggered ability%'
```

- 预测执行：成功，1 行
- 标准执行：成功，2059 行

### question_id=410

- 数据库：`card_games`
- 难度：`simple`
- 问题：Is there any card from Erica Yang artist in pauper format and available in paper? If so, indicate its ID.
- Evidence：available in paper refers to availability = 'paper'

预测 SQL：

```sql
SELECT c.id FROM cards c JOIN legalities l ON c.uuid = l.uuid WHERE c.artist = 'Erica Yang' AND l.format = 'pauper' AND c.availability LIKE '%paper%'
```

标准 SQL：

```sql
SELECT T1.id FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T1.artist = 'Erica Yang' AND T2.format = 'pauper' AND T1.availability = 'paper'
```

- 预测执行：成功，23 行
- 标准执行：成功，5 行

### question_id=417

- 数据库：`card_games`
- 难度：`moderate`
- 问题：What percentage of Japanese translated sets are expansion sets?
- Evidence：Japanese translated refers to language = 'Japanese'; expansion sets refers to type = 'expansion'; percentage = DIVIDE(COUNT(language = 'Japanese'),COUNT(language))*100

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN s.type = 'expansion' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) AS percentage FROM set_translations st JOIN sets s ON st.setCode = s.code WHERE st.language = 'Japanese'
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.language = 'Japanese' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(T1.id) FROM sets AS T1 INNER JOIN set_translations AS T2 ON T1.code = T2.setCode WHERE T1.type = 'expansion'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=425

- 数据库：`card_games`
- 难度：`simple`
- 问题：What are the card numbers that don't have multiple faces on a single card and have the subtypes Angel and Wizard?
- Evidence：don't have multiple faces on a single card side is null

预测 SQL：

```sql
SELECT number FROM cards WHERE side IS NULL AND (',' || subtypes || ',') LIKE '%,Angel,%' AND (',' || subtypes || ',') LIKE '%,Wizard,%'
```

标准 SQL：

```sql
SELECT id FROM cards WHERE subtypes = 'Angel,Wizard' AND side IS NULL
```

- 预测执行：成功，5 行
- 标准执行：成功，5 行

### question_id=428

- 数据库：`card_games`
- 难度：`simple`
- 问题：What is the name of set number 5 and its translation?
- Evidence：set number 5 refers to id = 5

预测 SQL：

```sql
SELECT s.name, st.translation FROM sets s LEFT JOIN set_translations st ON s.code = st.setCode WHERE s.id = 5
```

标准 SQL：

```sql
SELECT T1.name, T2.translation FROM sets AS T1 INNER JOIN set_translations AS T2 ON T1.code = T2.setCode WHERE T2.id = 5 GROUP BY T1.name, T2.translation
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=431

- 数据库：`card_games`
- 难度：`challenging`
- 问题：Which set is not available outside of the United States and has foil cards with Japanese writing on them? Please include the set ID in your response.
- Evidence：available outside of the United States refers to isForeignOnly = 1; has foil cards refers to isFoilOnly = 1; with Japanese writing on them refers to language = 'Japanese'

预测 SQL：

```sql
SELECT DISTINCT s.id, s.name FROM sets s JOIN set_translations st ON st.setCode = s.code WHERE s.isForeignOnly = 0 AND s.isFoilOnly = 1 AND st.language = 'Japanese'
```

标准 SQL：

```sql
SELECT T1.name, T1.id FROM sets AS T1 INNER JOIN set_translations AS T2 ON T1.code = T2.setCode WHERE T2.language = 'Japanese' AND T1.isFoilOnly = 1 AND T1.isForeignOnly = 0
```

- 预测执行：成功，10 行
- 标准执行：成功，10 行

### question_id=432

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Which Russian set of cards contains the most cards overall?
- Evidence：Russian refers to language = 'Russian'; contains the most cards overall refers to MAX(baseSetSize)

预测 SQL：

```sql
SELECT s.name FROM sets s JOIN set_translations st ON s.code = st.setCode WHERE st.language = 'Russian' ORDER BY s.baseSetSize DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.id FROM sets AS T1 INNER JOIN set_translations AS T2 ON T1.code = T2.setCode WHERE T2.language = 'Russian' GROUP BY T1.baseSetSize ORDER BY T1.baseSetSize DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=433

- 数据库：`card_games`
- 难度：`moderate`
- 问题：What is the percentage of the set of cards that have Chinese Simplified as the language and are only available for online games?
- Evidence：are only available for online games refers to isOnlineOnly = 1; percentage = DIVIDE(COUNT(isOnlineOnly = 1),COUNT(isOnlineOnly))*100

预测 SQL：

```sql
SELECT SUM(CASE WHEN s.isOnlineOnly = 1 THEN 1.0 ELSE 0.0 END) * 100.0 / COUNT(*) AS percentage FROM set_translations AS st JOIN sets AS s ON st.setCode = s.code WHERE st.language = 'Chinese Simplified'
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.language = 'Chinese Simplified' AND T1.isOnlineOnly = 1 THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(*) FROM sets AS T1 INNER JOIN set_translations AS T2 ON T1.code = T2.setCode
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=437

- 数据库：`card_games`
- 难度：`simple`
- 问题：Among black card borders, which card has full artwork?
- Evidence：white card borders refers to borderColor = 'white'; has full artwork refers to isFullArt = 1

预测 SQL：

```sql
SELECT name FROM cards WHERE borderColor = 'black' AND isFullArt = 1
```

标准 SQL：

```sql
SELECT id FROM cards WHERE borderColor = 'black' AND isFullArt = 1
```

- 预测执行：成功，471 行
- 标准执行：成功，471 行

### question_id=441

- 数据库：`card_games`
- 难度：`simple`
- 问题：State the set code of the set with release date of 07/13/2007?
- Evidence：-

预测 SQL：

```sql
SELECT code FROM sets WHERE releaseDate = '2007-07-13'
```

标准 SQL：

```sql
SELECT T2.setCode FROM sets AS T1 INNER JOIN set_translations AS T2 ON T2.setCode = T1.code WHERE T1.releaseDate = '2007-07-13'
```

- 预测执行：成功，2 行
- 标准执行：成功，10 行

### question_id=442

- 数据库：`card_games`
- 难度：`simple`
- 问题：Mention the base set size and set code of the set that was in block named "Masques" and "Mirage".
- Evidence：-

预测 SQL：

```sql
SELECT baseSetSize, code FROM sets WHERE block = 'Masques' OR block = 'Mirage'
```

标准 SQL：

```sql
SELECT DISTINCT T1.baseSetSize, T2.setCode FROM sets AS T1 INNER JOIN set_translations AS T2 ON T2.setCode = T1.code WHERE T1.block IN ('Masques', 'Mirage')
```

- 预测执行：成功，9 行
- 标准执行：成功，3 行

### question_id=443

- 数据库：`card_games`
- 难度：`simple`
- 问题：Give the code of sets have expansion type of 'expansion'?
- Evidence：code of sets refers to setCode

预测 SQL：

```sql
SELECT code FROM sets WHERE type = 'expansion'
```

标准 SQL：

```sql
SELECT T2.setCode FROM sets AS T1 INNER JOIN set_translations AS T2 ON T2.setCode = T1.code WHERE T1.type = 'expansion' GROUP BY T2.setCode
```

- 预测执行：成功，87 行
- 标准执行：成功，61 行

### question_id=444

- 数据库：`card_games`
- 难度：`simple`
- 问题：Name the foreign name of the card that has boros watermark? List out the type of this card.
- Evidence：-

预测 SQL：

```sql
SELECT T1.name, T2.type FROM foreign_data AS T1 INNER JOIN cards AS T2 ON T1.uuid = T2.uuid WHERE T2.watermark = 'boros'
```

标准 SQL：

```sql
SELECT DISTINCT T1.name, T1.type FROM cards AS T1 INNER JOIN foreign_data AS T2 ON T2.uuid = T1.uuid WHERE T1.watermark = 'boros'
```

- 预测执行：成功，1052 行
- 标准执行：成功，95 行

### question_id=445

- 数据库：`card_games`
- 难度：`simple`
- 问题：What is the language and flavor text of the card that has colorpie watermark? List out the type of this card.
- Evidence：-

预测 SQL：

```sql
SELECT fd.language, fd.flavorText, c.type FROM foreign_data fd, cards c WHERE fd.uuid = c.uuid AND c.watermark = 'colorpie'
```

标准 SQL：

```sql
SELECT DISTINCT T2.language, T2.flavorText FROM cards AS T1 INNER JOIN foreign_data AS T2 ON T2.uuid = T1.uuid WHERE T1.watermark = 'colorpie'
```

- 预测执行：成功，2 行
- 标准执行：成功，2 行

### question_id=446

- 数据库：`card_games`
- 难度：`moderate`
- 问题：What is percentage of the cards with a converted Mana Cost of 10 in set of Abyssal Horror?
- Evidence：set of Abyssal Horror refers to name = 'Abyssal Horror'; percentage refers to DIVIDE(COUNT(convertedManaCost = 16),COUNT(convertedManaCost))*100

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN convertedManaCost = 10 THEN 1.0 ELSE 0.0 END) AS REAL) * 100.0 / COUNT(convertedManaCost) AS percentage FROM cards WHERE setCode IN (SELECT setCode FROM cards WHERE name = 'Abyssal Horror')
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T1.convertedManaCost = 10 THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(T1.id), T1.name FROM cards AS T1 INNER JOIN sets AS T2 ON T2.code = T1.setCode WHERE T1.name = 'Abyssal Horror'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=447

- 数据库：`card_games`
- 难度：`simple`
- 问题：Give the code of sets have expansion commander type?
- Evidence：code of sets refers to setCode

预测 SQL：

```sql
SELECT DISTINCT code FROM sets WHERE type = 'commander'
```

标准 SQL：

```sql
SELECT T2.setCode FROM sets AS T1 INNER JOIN set_translations AS T2 ON T2.setCode = T1.code WHERE T1.type = 'commander'
```

- 预测执行：成功，14 行
- 标准执行：成功，70 行

### question_id=448

- 数据库：`card_games`
- 难度：`simple`
- 问题：Name the foreign name of the card that has abzan watermark? List out the type of this card.
- Evidence：-

预测 SQL：

```sql
SELECT T1.name, T2.type FROM foreign_data AS T1 INNER JOIN cards AS T2 ON T1.uuid = T2.uuid WHERE T2.watermark = 'abzan'
```

标准 SQL：

```sql
SELECT DISTINCT T1.name, T1.type FROM cards AS T1 INNER JOIN foreign_data AS T2 ON T2.uuid = T1.uuid WHERE T1.watermark = 'abzan'
```

- 预测执行：成功，480 行
- 标准执行：成功，47 行

### question_id=454

- 数据库：`card_games`
- 难度：`simple`
- 问题：Among the cards with a white border color, how many of them have unknown power?
- Evidence：unknown power refers to power = '*' or power is null

预测 SQL：

```sql
SELECT COUNT(*) FROM cards WHERE borderColor = 'white' AND (power = '*' OR power IS NULL)
```

标准 SQL：

```sql
SELECT SUM(CASE WHEN power LIKE '%*%' OR power IS NULL THEN 1 ELSE 0 END) FROM cards WHERE borderColor = 'white'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=458

- 数据库：`card_games`
- 难度：`simple`
- 问题：How many artists have designed a card with a black border color and is available in both "arena" and "mtgo" printing type?
- Evidence：available in both "arena" and "mtgo" refers to availability like '%arena,mtgo%'

预测 SQL：

```sql
SELECT COUNT(DISTINCT artist) FROM cards WHERE borderColor = 'black' AND availability LIKE '%arena,mtgo%'
```

标准 SQL：

```sql
SELECT COUNT(CASE WHEN availability LIKE '%arena,mtgo%' AND borderColor = 'black' THEN 1 ELSE NULL END) FROM cards
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=463

- 数据库：`card_games`
- 难度：`simple`
- 问题：How many translations are there for the set of cards with "Angel of Mercy" in it?
- Evidence：set of cards with "Angel of Mercy" in it refers to name = 'Angel of Mercy'

预测 SQL：

```sql
SELECT COUNT(translation) FROM set_translations WHERE setCode IN (SELECT DISTINCT setCode FROM cards WHERE name = 'Angel of Mercy')
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT translation) FROM set_translations WHERE setCode IN ( SELECT setCode FROM cards WHERE name = 'Angel of Mercy' ) AND translation IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=465

- 数据库：`card_games`
- 难度：`moderate`
- 问题：For the set of cards with "Ancestor's Chosen" in it, is there a Korean version of it?
- Evidence：set of cards with "Ancestor''s Chosen" in it refers to name = 'Ancestor''s Chosen'; Korean version refers to language = 'Korean'

预测 SQL：

```sql
SELECT COUNT(T1.language) FROM foreign_data AS T1 INNER JOIN cards AS T2 ON T1.uuid = T2.uuid WHERE T2.name = 'Ancestor''s Chosen' AND T1.language = 'Korean'
```

标准 SQL：

```sql
SELECT IIF(SUM(CASE WHEN T2.language = 'Korean' AND T2.translation IS NOT NULL THEN 1 ELSE 0 END) > 0, 'YES', 'NO') FROM cards AS T1 INNER JOIN set_translations AS T2 ON T2.setCode = T1.setCode WHERE T1.name = 'Ancestor''s Chosen'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=469

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Did the set of cards with "Angel of Mercy" appear on Magic: The Gathering Online?
- Evidence：card set "Angel of Mercy" refers to name = 'Angel of Mercy'; appear on Magic: The Gathering Online refers to mtgoCode is NOT NULL and vice versa

预测 SQL：

```sql
SELECT COUNT(DISTINCT s.code) FROM cards c JOIN sets s ON c.setCode = s.code WHERE c.name = 'Angel of Mercy' AND s.mtgoCode IS NOT NULL
```

标准 SQL：

```sql
SELECT IIF(T2.mtgoCode IS NOT NULL, 'YES', 'NO') FROM cards AS T1 INNER JOIN sets AS T2 ON T2.code = T1.setCode WHERE T1.name = 'Angel of Mercy'
```

- 预测执行：成功，1 行
- 标准执行：成功，15 行

### question_id=473

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Is the set of cards with Adarkar Valkyrie only available outside the United States?
- Evidence：card set Adarkar Valkyrie refers to name = 'Adarkar Valkyrie'; isForeignOnly = 1 means only available outside the United States;

预测 SQL：

```sql
SELECT DISTINCT s.isForeignOnly FROM cards c JOIN sets s ON c.setCode = s.code WHERE c.name = 'Adarkar Valkyrie'
```

标准 SQL：

```sql
SELECT IIF(isForeignOnly = 1, 'YES', 'NO') FROM cards AS T1 INNER JOIN sets AS T2 ON T2.code = T1.setCode WHERE T1.name = 'Adarkar Valkyrie'
```

- 预测执行：成功，1 行
- 标准执行：成功，5 行

### question_id=476

- 数据库：`card_games`
- 难度：`simple`
- 问题：Please list the name of the cards in the set Coldsnap with the highest converted mana cost.
- Evidence：card set Coldsnap refers to name = 'Coldsnap'

预测 SQL：

```sql
SELECT c.name FROM cards c JOIN sets s ON c.setCode = s.code WHERE s.name = 'Coldsnap' AND c.convertedManaCost = (SELECT MAX(c2.convertedManaCost) FROM cards c2 JOIN sets s2 ON c2.setCode = s2.code WHERE s2.name = 'Coldsnap')
```

标准 SQL：

```sql
SELECT T1.name FROM cards AS T1 INNER JOIN sets AS T2 ON T2.code = T1.setCode WHERE T2.name = 'Coldsnap' ORDER BY T1.convertedManaCost DESC LIMIT 1
```

- 预测执行：成功，12 行
- 标准执行：成功，1 行

### question_id=482

- 数据库：`card_games`
- 难度：`simple`
- 问题：What's the German type of the card "Ancestor's Chosen"?
- Evidence：German refers to language = 'German'; "Ancestor's Chosen" refers to name = 'Ancestor''s Chosen'

预测 SQL：

```sql
SELECT T1.type FROM foreign_data AS T1 INNER JOIN cards AS T2 ON T1.uuid = T2.uuid WHERE T2.name = 'Ancestor''s Chosen' AND T1.language = 'German'
```

标准 SQL：

```sql
SELECT DISTINCT T1.type FROM cards AS T1 INNER JOIN foreign_data AS T2 ON T2.uuid = T1.uuid WHERE T1.name = 'Ancestor''s Chosen' AND T2.language = 'German'
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=484

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Please list the Italian names of the cards in the set Coldsnap with the highest converted mana cost.
- Evidence：card set Coldsnap refers to name = 'Coldsnap'; Italian refers to language = 'Italian'; highest converted mana cost refers to MAX(convertedManaCost)

预测 SQL：

```sql
SELECT fd.name FROM foreign_data fd JOIN cards c ON fd.uuid = c.uuid JOIN sets s ON c.setCode = s.code WHERE s.name = 'Coldsnap' AND fd.language = 'Italian' AND c.convertedManaCost = (SELECT MAX(c2.convertedManaCost) FROM cards c2 JOIN sets s2 ON c2.setCode = s2.code WHERE s2.name = 'Coldsnap')
```

标准 SQL：

```sql
SELECT T2.name FROM foreign_data AS T1 INNER JOIN cards AS T2 ON T2.uuid = T1.uuid INNER JOIN sets AS T3 ON T3.code = T2.setCode WHERE T3.name = 'Coldsnap' AND T1.language = 'Italian' ORDER BY T2.convertedManaCost DESC
```

- 预测执行：成功，12 行
- 标准执行：成功，155 行

### question_id=486

- 数据库：`card_games`
- 难度：`moderate`
- 问题：What is the percentage of the cards with a converted mana cost of 7 in the set Coldsnap?
- Evidence：converted mana cost of 7 refers to convertedManaCost = 7; card set Coldsnap refers to name = 'Coldsnap'; percentage = DIVIDE(SUM(convertedManaCost = 7), SUM(convertedManaCost))*100

预测 SQL：

```sql
SELECT CAST(SUM(convertedManaCost = 7) AS REAL) * 100.0 / SUM(convertedManaCost) AS percentage FROM cards JOIN sets ON cards.setCode = sets.code WHERE sets.name = 'Coldsnap'
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T1.convertedManaCost = 7 THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(T1.id) FROM cards AS T1 INNER JOIN sets AS T2 ON T2.code = T1.setCode WHERE T2.name = 'Coldsnap'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=494

- 数据库：`card_games`
- 难度：`challenging`
- 问题：For all cards illustrated by Jim Pavelec. and describe the text of the ruling of these cards. Do these cards have missing or degraded properties and values.
- Evidence：all cards illustrated by Jim Pavelec refers to artist = 'Jim Pavelec'; the text of the ruling refers to text; cards have missing or degraded properties and values if hasContentWarning = 1 else it doesn't have;

预测 SQL：

```sql
SELECT T1.text, T2.hasContentWarning FROM rulings AS T1 INNER JOIN cards AS T2 ON T1.uuid = T2.uuid WHERE T2.artist = 'Jim Pavelec'
```

标准 SQL：

```sql
SELECT T2.text , CASE WHEN T1.hasContentWarning = 1 THEN 'YES' ELSE 'NO' END FROM cards AS T1 INNER JOIN rulings AS T2 ON T2.uuid = T1.uuid WHERE T1.artist = 'Jim Pavelec'
```

- 预测执行：成功，113 行
- 标准执行：成功，113 行

### question_id=499

- 数据库：`card_games`
- 难度：`moderate`
- 问题：How many translations of the name of the set "Tenth Edition"?
- Evidence：translations of the name refers to translation; translation is not NULL; set "Salvat 2011" refers to name = 'Tenth Edition'

预测 SQL：

```sql
SELECT COUNT(T1.translation) FROM set_translations AS T1 JOIN sets AS T2 ON T1.setCode = T2.code WHERE T2.name = 'Tenth Edition' AND T1.translation IS NOT NULL
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T2.translation) FROM sets AS T1 INNER JOIN set_translations AS T2 ON T2.setCode = T1.code WHERE T1.name = 'Tenth Edition' AND T2.translation IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=500

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Tell the Japanese name of the set which card "Fellwar Stone" is in it.
- Evidence：Japanese name refers to language = 'Japanese'; card "Fellwar Stone" refers to name = 'Fellwar Stone'

预测 SQL：

```sql
SELECT st.translation FROM cards c JOIN set_translations st ON c.setCode = st.setCode WHERE c.name = 'Fellwar Stone' AND st.language = 'Japanese'
```

标准 SQL：

```sql
SELECT T2.translation FROM cards AS T1 INNER JOIN set_translations AS T2 ON T2.setCode = T1.setCode WHERE T1.name = 'Fellwar Stone' AND T2.language = 'Japanese' AND T2.translation IS NOT NULL
```

- 预测执行：成功，7 行
- 标准执行：成功，5 行

### question_id=514

- 数据库：`card_games`
- 难度：`simple`
- 问题：In duels, what are the top 10 cards with the highest uncoverted mana cost?
- Evidence：duels refer to format = 'duel'; the highest uncoverted mana cost refers to MAX(manaCost)

预测 SQL：

```sql
SELECT c.name FROM cards c JOIN legalities l ON c.uuid = l.uuid WHERE l.format = 'duel' GROUP BY c.name ORDER BY MAX(c.manaCost) DESC LIMIT 10
```

标准 SQL：

```sql
SELECT DISTINCT name FROM cards WHERE uuid IN ( SELECT uuid FROM legalities WHERE format = 'duel' ) ORDER BY manaCost DESC LIMIT 0, 10
```

- 预测执行：成功，10 行
- 标准执行：成功，10 行

### question_id=515

- 数据库：`card_games`
- 难度：`moderate`
- 问题：When was the oldest mythic card released and what are its legal play formats?
- Evidence：the oldest card refers to MIN(originalReleaseDate); mythic card refers to rarity = 'mythic'; legal play refers to status = 'legal'; play format refers to format

预测 SQL：

```sql
SELECT c.originalReleaseDate, l.format FROM cards c JOIN legalities l ON c.uuid = l.uuid WHERE c.rarity = 'mythic' AND c.originalReleaseDate = (SELECT MIN(originalReleaseDate) FROM cards WHERE rarity = 'mythic') AND l.status = 'Legal'
```

标准 SQL：

```sql
SELECT T1.originalReleaseDate, T2.format FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T1.rarity = 'mythic' AND T1.originalReleaseDate IS NOT NULL AND T2.status = 'Legal' ORDER BY T1.originalReleaseDate LIMIT 1
```

- 预测执行：成功，5 行
- 标准执行：成功，1 行

### question_id=517

- 数据库：`card_games`
- 难度：`moderate`
- 问题：How many rare enchantment Abundance cards are there whose play format status are all legal?
- Evidence：rare refers to rarity = 'rare'; enchantment card refers to types = 'Enchantment'; Abundance cards refers to name = 'Abundance'; format status are all legal refers to status = 'Legal'

预测 SQL：

```sql
SELECT COUNT(*) FROM cards WHERE name = 'Abundance' AND rarity = 'rare' AND types = 'Enchantment'
```

标准 SQL：

```sql
SELECT COUNT(T1.id) FROM cards AS T1 INNER JOIN legalities AS T2 ON T2.uuid = T1.uuid WHERE T1.rarity = 'rare' AND T1.types = 'Enchantment' AND T1.name = 'Abundance' AND T2.status = 'Legal'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=519

- 数据库：`card_games`
- 难度：`simple`
- 问题：What is the language of the "Battlebond" set?
- Evidence："Battlebond" set refers to name = 'Battlebond'

预测 SQL：

```sql
SELECT T1.language FROM set_translations AS T1 INNER JOIN sets AS T2 ON T1.setCode = T2.code WHERE T2.name = 'Battlebond'
```

标准 SQL：

```sql
SELECT language FROM set_translations WHERE id IN ( SELECT id FROM sets WHERE name = 'Battlebond' )
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=520

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Who is the illustrator that illustrated the least amount of cards? List the format of play of the cards that he/she illustrated.
- Evidence：format of the cards refers to format; illustrator refers to artist; the least amount of cards refers to MIN(artist)

预测 SQL：

```sql
SELECT T1.artist, T2.format FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T1.artist = (SELECT artist FROM cards GROUP BY artist ORDER BY COUNT(*) ASC LIMIT 1)
```

标准 SQL：

```sql
SELECT T1.artist, T2.format FROM cards AS T1 INNER JOIN legalities AS T2 ON T2.uuid = T1.uuid GROUP BY T1.artist ORDER BY COUNT(T1.id) ASC LIMIT 1
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=523

- 数据库：`card_games`
- 难度：`challenging`
- 问题：What is the annual average number of sets that were released between 1/1/2012 to 12/31/2015? Indicate the common langugage of the card.
- Evidence：AVG(id); releaseDate BETWEEN 1/1/2012 AND 12/31/2015; the common language refers to MAX(COUNT(language))

预测 SQL：

```sql
SELECT CAST(COUNT(T1.id) AS REAL) / COUNT(DISTINCT strftime('%Y', T1.releaseDate)) AS annual_average, (SELECT T2.language FROM set_translations T2 INNER JOIN sets T3 ON T2.setCode = T3.code WHERE T3.releaseDate BETWEEN '2012-01-01' AND '2015-12-31' GROUP BY T2.language ORDER BY COUNT(T2.language) DESC LIMIT 1) AS common_language FROM sets T1 WHERE T1.releaseDate BETWEEN '2012-01-01' AND '2015-12-31'
```

标准 SQL：

```sql
SELECT (CAST(SUM(T1.id) AS REAL) / COUNT(T1.id)) / 4, T2.language FROM sets AS T1 INNER JOIN set_translations AS T2 ON T1.id = T2.id WHERE T1.releaseDate BETWEEN '2012-01-01' AND '2015-12-31' GROUP BY T1.releaseDate ORDER BY COUNT(T2.language) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=529

- 数据库：`card_games`
- 难度：`moderate`
- 问题：Find and list the names of sets which doesn't have Japanese translation but have Korean translation.
- Evidence：names of sets refers to name; doesn't have Japanese translation refers to language not like '%Japanese%'; have Korean translation refers to language = 'Korean'

预测 SQL：

```sql
SELECT T1.name FROM sets AS T1 WHERE EXISTS (SELECT 1 FROM set_translations WHERE setCode = T1.code AND language = 'Korean') AND NOT EXISTS (SELECT 1 FROM set_translations WHERE setCode = T1.code AND language LIKE '%Japanese%')
```

标准 SQL：

```sql
SELECT name FROM sets WHERE code IN ( SELECT setCode FROM set_translations WHERE language = 'Korean' AND language NOT LIKE '%Japanese%' )
```

- 预测执行：成功，0 行
- 标准执行：成功，121 行

### question_id=530

- 数据库：`card_games`
- 难度：`moderate`
- 问题：List all the frame styles and cards Allen Williams worked on and find any banned cards if there are any.
- Evidence：frame styles refers to frameVersion; cards Allen Williams worked on refers to artist = 'Allen Williams'; banned cards refers to status = 'Banned'

预测 SQL：

```sql
SELECT DISTINCT c.frameVersion, c.name, l.status FROM cards c LEFT JOIN legalities l ON c.uuid = l.uuid WHERE c.artist = 'Allen Williams'
```

标准 SQL：

```sql
SELECT DISTINCT T1.frameVersion, T1.name , IIF(T2.status = 'Banned', T1.name, 'NO') FROM cards AS T1 INNER JOIN legalities AS T2 ON T1.uuid = T2.uuid WHERE T1.artist = 'Allen Williams'
```

- 预测执行：成功，83 行
- 标准执行：成功，83 行

### question_id=533

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：How many users last accessed the website after 2014/9/1?
- Evidence：last accessed after 2014/9/1 refers to LastAccessDate > '2014-09-01'

预测 SQL：

```sql
SELECT COUNT(Id) FROM users WHERE LastAccessDate > '2014-09-01'
```

标准 SQL：

```sql
SELECT COUNT(Id) FROM users WHERE date(LastAccessDate) > '2014-09-01'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=556

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：What is the average number of badges obtained by a user with over 200 views?
- Evidence：user with over 200 views refers to Views > 200; average number of badges = Divide (Count(Id), Count(DisplayName))

预测 SQL：

```sql
SELECT CAST(COUNT(T1.Id) AS REAL) / COUNT(T2.DisplayName) FROM badges AS T1 INNER JOIN users AS T2 ON T1.UserId = T2.Id WHERE T2.Views > 200
```

标准 SQL：

```sql
SELECT CAST(COUNT(T1.Id) AS REAL) / COUNT(DISTINCT T2.DisplayName) FROM badges AS T1 INNER JOIN users AS T2 ON T1.UserId = T2.Id WHERE T2.Views > 200
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=565

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：User No.23853 gave a comment to a post at 9:08:18 on 2013/7/12, was that post well-finished?
- Evidence：user no. 23853 refers to UserId = '23853'; at 9:08:18 on 2013/7/12 refers to CreationDate = '2013-07-12 09:08:18.0'; not well-finished refers to ClosedDate IS NULL and vice versa

预测 SQL：

```sql
SELECT p.ClosedDate FROM comments c JOIN posts p ON c.PostId = p.Id WHERE c.UserId = 23853 AND c.CreationDate = '2013-07-12 09:08:18.0'
```

标准 SQL：

```sql
SELECT IIF(T2.ClosedDate IS NULL, 'NOT well-finished', 'well-finished') AS resylt FROM comments AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T1.UserId = 23853 AND T1.CreationDate = '2013-07-12 09:08:18.0'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=571

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：For the user No.24, how many times is the number of his/her posts compared to his/her votes?
- Evidence：user no. 24 refers to UserId = OwnerUserId = '24'; times of his/her post than votes = Divide (Count(post.Id), Count(votes.Id))

预测 SQL：

```sql
SELECT CAST((SELECT COUNT(Id) FROM posts WHERE OwnerUserId = 24) AS REAL) / (SELECT COUNT(Id) FROM votes WHERE UserId = 24) AS result
```

标准 SQL：

```sql
SELECT CAST(COUNT(T2.Id) AS REAL) / COUNT(DISTINCT T1.Id) FROM votes AS T1 INNER JOIN posts AS T2 ON T1.UserId = T2.OwnerUserId WHERE T1.UserId = 24
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=581

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：Who is the editor of the post titled 'Open source tools for visualizing multi-dimensional data?'
- Evidence：'Open source tools for visualizing multi-dimensional data' is the Title of Post; editor refers to DisplayName;

预测 SQL：

```sql
SELECT u.DisplayName FROM posts p JOIN users u ON p.LastEditorUserId = u.Id WHERE p.Title = 'Open source tools for visualizing multi-dimensional data?'
```

标准 SQL：

```sql
SELECT T2.DisplayName FROM posts AS T1 INNER JOIN users AS T2 ON T1.OwnerUserId = T2.Id WHERE T1.Title = 'Open source tools for visualizing multi-dimensional data?'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=582

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：List the title of posts which were edited by Vebjorn Ljosa.
- Evidence："Vebjorn Ljosa" is the DisplayName; last edited refers to LastEditorUserId

预测 SQL：

```sql
SELECT p.Title FROM posts p JOIN users u ON p.LastEditorUserId = u.Id WHERE u.DisplayName = 'Vebjorn Ljosa'
```

标准 SQL：

```sql
SELECT T1.Title FROM posts AS T1 INNER JOIN users AS T2 ON T1.OwnerUserId = T2.Id WHERE T2.DisplayName = 'Vebjorn Ljosa'
```

- 预测执行：成功，2 行
- 标准执行：成功，4 行

### question_id=584

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：Write all the comments left by users who edited the post titled 'Why square the difference instead of taking the absolute value in standard deviation?'
- Evidence："Why square the difference instead of taking the absolute value in standard deviation?" is the Title of post;

预测 SQL：

```sql
-- EMPTY SQL --
```

标准 SQL：

```sql
SELECT T2.Comment FROM posts AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.PostId WHERE T1.Title = 'Why square the difference instead of taking the absolute value in standard deviation?'
```

- 预测执行：`EMPTY_SQL`
- 标准执行：成功，8 行

### question_id=586

- 数据库：`codebase_community`
- 难度：`challenging`
- 问题：Which user added a bounty amount of 50 to the post title mentioning variance?
- Evidence：bounty amount of 50 refers to BountyAmount = 50; user refers to DisplayName; title mentioning variance refers to Title include 'variance'

预测 SQL：

```sql
SELECT u.DisplayName FROM votes v JOIN posts p ON v.PostId = p.Id JOIN users u ON v.UserId = u.Id WHERE v.BountyAmount = 50 AND p.Title LIKE '%variance%'
```

标准 SQL：

```sql
SELECT T3.DisplayName, T1.Title FROM posts AS T1 INNER JOIN votes AS T2 ON T1.Id = T2.PostId INNER JOIN users AS T3 ON T3.Id = T2.UserId WHERE T2.BountyAmount = 50 AND T1.Title LIKE '%variance%'
```

- 预测执行：成功，2 行
- 标准执行：成功，2 行

### question_id=590

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Which user ID has the lowest view?
- Evidence：lowest views refers to Min(Views)

预测 SQL：

```sql
SELECT Id FROM users ORDER BY Views ASC LIMIT 1
```

标准 SQL：

```sql
SELECT Id FROM users WHERE Views = ( SELECT MIN(Views) FROM users )
```

- 预测执行：成功，1 行
- 标准执行：成功，20198 行

### question_id=593

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：How many users from New York have a teacher and supporter badge?
- Evidence："Supporter" and "Teachers" are both Name of badge; 'New York' is the Location; user refers to UserId

预测 SQL：

```sql
SELECT COUNT(*) AS count FROM (SELECT u.Id FROM users u JOIN badges b ON u.Id = b.UserId WHERE u.Location = 'New York' AND b.Name IN ('Teacher', 'Supporter') GROUP BY u.Id HAVING COUNT(DISTINCT b.Name) = 2)
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.Id) FROM badges AS T1 INNER JOIN users AS T2 ON T1.UserId = T2.Id WHERE T1.Name IN ('Supporter', 'Teacher') AND T2.Location = 'New York'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=594

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Which user created post ID 1 and what is the reputation of this user?
- Evidence：-

预测 SQL：

```sql
SELECT u.DisplayName, u.Reputation FROM posts p JOIN users u ON p.OwnerUserId = u.Id WHERE p.Id = 1
```

标准 SQL：

```sql
SELECT T2.Id, T2.Reputation FROM comments AS T1 INNER JOIN users AS T2 ON T1.UserId = T2.Id WHERE T1.PostId = 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=595

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：Which user have only one post history per post and having at least 1000 views?
- Evidence：having at least 1000 view refers to Views > = 1000; user refers to UserId

预测 SQL：

```sql
SELECT T1.UserId FROM postHistory AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T2.ViewCount >= 1000 AND T1.UserId IN (SELECT UserId FROM postHistory GROUP BY UserId HAVING COUNT(*) = 1)
```

标准 SQL：

```sql
SELECT T2.UserId FROM users AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.UserId INNER JOIN posts AS T3 ON T2.PostId = T3.Id WHERE T3.ViewCount >= 1000 GROUP BY T2.UserId HAVING COUNT(DISTINCT T2.PostHistoryTypeId) = 1
```

- 预测执行：成功，16 行
- 标准执行：成功，94 行

### question_id=596

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Which users have posted the most comments. List out the user's badge?
- Evidence：user with the most comments refers to UserId where Max(Count(Id)

预测 SQL：

```sql
SELECT b.Name FROM badges b WHERE b.UserId = (SELECT UserId FROM comments GROUP BY UserId ORDER BY COUNT(Id) DESC LIMIT 1)
```

标准 SQL：

```sql
SELECT Name FROM badges AS T1 INNER JOIN comments AS T2 ON T1.UserId = t2.UserId GROUP BY T2.UserId ORDER BY COUNT(T2.UserId) DESC LIMIT 1
```

- 预测执行：成功，456 行
- 标准执行：成功，1 行

### question_id=600

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：List out all post that are related to post ID 61217 and what is the popularity of this post?
- Evidence：post related refers to RelatedPostId; popularity refers to ViewCount

预测 SQL：

```sql
SELECT pl.RelatedPostId, p.ViewCount FROM postLinks pl JOIN posts p ON p.Id = 61217 WHERE pl.PostId = 61217
```

标准 SQL：

```sql
SELECT T1.ViewCount FROM posts AS T1 INNER JOIN postLinks AS T2 ON T1.Id = T2.PostId WHERE T2.PostId = 61217
```

- 预测执行：成功，10 行
- 标准执行：成功，10 行

### question_id=602

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：List out all post ID with score more than 60 and list out all the user ID that created these post.
- Evidence：score more than 60 refers to Score > 60

预测 SQL：

```sql
SELECT Id, OwnerUserId FROM posts WHERE Score > 60
```

标准 SQL：

```sql
SELECT PostId, UserId FROM postHistory WHERE PostId IN ( SELECT Id FROM posts WHERE Score > 60 )
```

- 预测执行：成功，96 行
- 标准执行：成功，535 行

### question_id=603

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：What is the sum of favourite count gained by user ID 686 in 2011?
- Evidence：in 2011 refers to year (CreatinDate) = 2011

预测 SQL：

```sql
SELECT SUM(FavoriteCount) FROM posts WHERE OwnerUserId = 686 AND strftime('%Y', CreaionDate) = '2011'
```

标准 SQL：

```sql
SELECT SUM(DISTINCT FavoriteCount) FROM posts WHERE Id IN ( SELECT PostId FROM postHistory WHERE UserId = 686 AND STRFTIME('%Y', CreationDate) = '2011' )
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=604

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：What is the average of the up votes and the average user age for users creating more than 10 posts?
- Evidence：creating more than 10 post refers to Count (UserId) > 10; average of the up votes = Divide (Sum(UpVotes), Count (UserId)); average age = Divide (Sum(Age), Count(UserId))

预测 SQL：

```sql
SELECT CAST(SUM(UpVotes) AS REAL) / COUNT(UserId) AS avg_upvotes, CAST(SUM(Age) AS REAL) / COUNT(UserId) AS avg_age FROM (SELECT u.Id AS UserId, u.UpVotes, u.Age FROM users u JOIN posts p ON u.Id = p.OwnerUserId GROUP BY u.Id HAVING COUNT(p.Id) > 10)
```

标准 SQL：

```sql
SELECT AVG(T1.UpVotes), AVG(T1.Age) FROM users AS T1 INNER JOIN ( SELECT OwnerUserId, COUNT(*) AS post_count FROM posts GROUP BY OwnerUserId HAVING post_count > 10) AS T2 ON T1.Id = T2.OwnerUserId
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=608

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：State the detailed content of the comment which was created on 7/19/2010 7:25:47 PM.
- Evidence：detailed content of the comment refers to Text; created on 7/19/2010 7:16:14 PM refers to CreationDate = '2010-07-19 19:16:14.0'

预测 SQL：

```sql
SELECT Text FROM comments WHERE CreationDate = '2010-07-19 19:25:47.0'
```

标准 SQL：

```sql
SELECT Text FROM comments WHERE CreationDate = '2010-07-19 19:16:14.0'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=610

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：What are the name of badge that users who have the highest reputation obtained?
- Evidence：highest reputation refers to Max(Reputation); user refers to UserId

预测 SQL：

```sql
SELECT T1.Name FROM badges AS T1 INNER JOIN users AS T2 ON T1.UserId = T2.Id WHERE T2.Reputation = (SELECT MAX(Reputation) FROM users)
```

标准 SQL：

```sql
SELECT T2.name FROM users AS T1 INNER JOIN badges AS T2 ON T1.Id = T2.UserId ORDER BY T1.Reputation DESC LIMIT 1
```

- 预测执行：成功，456 行
- 标准执行：成功，1 行

### question_id=620

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：State the number of views of users who obtained the badge on 7/19/2010 7:39:08 PM.
- Evidence：on 7/19/2010 7:39:08 PM refers to Date = '2010-07-19 19:39:08.0'

预测 SQL：

```sql
SELECT SUM(u.Views) FROM badges b JOIN users u ON b.UserId = u.Id WHERE b.Date = '2010-07-19 19:39:08.0'
```

标准 SQL：

```sql
SELECT T1.Views FROM users AS T1 INNER JOIN badges AS T2 ON T1.Id = T2.UserId WHERE T2.Date = '2010-07-19 19:39:08.0'
```

- 预测执行：成功，1 行
- 标准执行：成功，13 行

### question_id=625

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：How many users were from New York?
- Evidence：New York refers to Location;

预测 SQL：

```sql
SELECT COUNT(*) FROM users WHERE Location LIKE '%New York%'
```

标准 SQL：

```sql
SELECT COUNT(Id) FROM users WHERE Location = 'New York'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=628

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Which users have the highest number of views?
- Evidence：users have the highest number of views refer to DisplayName where MAX(Views);

预测 SQL：

```sql
SELECT DisplayName FROM users WHERE Views = (SELECT MAX(Views) FROM users)
```

标准 SQL：

```sql
SELECT Id, DisplayName FROM users WHERE Views = ( SELECT MAX(Views) FROM users )
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=630

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：What is the name of tags used by John Salvatier's?
- Evidence：DisplayName = 'John Salvatier';

预测 SQL：

```sql
SELECT DISTINCT t.TagName FROM posts p JOIN users u ON p.OwnerUserId = u.Id JOIN tags t ON p.Tags LIKE '%<' || t.TagName || '>%' WHERE u.DisplayName = 'John Salvatier' ORDER BY t.TagName
```

标准 SQL：

```sql
SELECT T3.Tags FROM users AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.UserId INNER JOIN posts AS T3 ON T2.PostId = T3.Id WHERE T1.DisplayName = 'John Salvatier'
```

- 预测执行：成功，25 行
- 标准执行：成功，86 行

### question_id=631

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：How many posts were created by Daniel Vassallo?
- Evidence：DisplayName = 'Daniel Vassallo';

预测 SQL：

```sql
SELECT COUNT(*) FROM posts p JOIN users u ON p.OwnerUserId = u.Id WHERE u.DisplayName = 'Daniel Vassallo'
```

标准 SQL：

```sql
SELECT COUNT(T1.Id) FROM users AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.UserId WHERE T1.DisplayName = 'Daniel Vassallo'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=632

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：How many votes were made by Harlan?
- Evidence：DisplayName = 'Harlan';

预测 SQL：

```sql
SELECT COUNT(v.Id) FROM votes v INNER JOIN users u ON v.UserId = u.Id WHERE u.DisplayName = 'Harlan'
```

标准 SQL：

```sql
SELECT COUNT(T1.Id) FROM users AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.UserId INNER JOIN votes AS T3 ON T3.PostId = T2.PostId WHERE T1.DisplayName = 'Harlan'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=635

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：How many posts by Matt Parker have more than 4 votes?
- Evidence：more than 4 votes refer to PostId > 4; DisplayName = 'Matt Parker';

预测 SQL：

```sql
SELECT COUNT(*) FROM posts p JOIN users u ON p.OwnerUserId = u.Id WHERE u.DisplayName = 'Matt Parker' AND p.Id > 4
```

标准 SQL：

```sql
SELECT COUNT(T1.Id) FROM users AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.UserId INNER JOIN posts AS T3 ON T2.PostId = T3.Id INNER JOIN votes AS T4 ON T4.PostId = T3.Id WHERE T1.DisplayName = 'Matt Parker' GROUP BY T2.PostId, T4.Id HAVING COUNT(T4.Id) > 4
```

- 预测执行：成功，1 行
- 标准执行：成功，12 行

### question_id=639

- 数据库：`codebase_community`
- 难度：`challenging`
- 问题：Based on posts posted by Community, calculate the percentage of posts that use the R language.
- Evidence：DIVIDE(COUNT(PostId WHERE TagName = 'r')), (COUNT(PostId WHERE DisplayName = 'Community')) as percentage; R language refers to tagname = 'r'

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN t.TagName = 'r' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(p.Id) AS percentage FROM posts p JOIN users u ON p.OwnerUserId = u.Id LEFT JOIN tags t ON t.WikiPostId = p.Id OR t.ExcerptPostId = p.Id WHERE u.DisplayName = 'Community'
```

标准 SQL：

```sql
SELECT CAST(SUM(IIF(T3.TagName = 'r', 1, 0)) AS REAL) * 100 / COUNT(T1.Id) FROM users AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.UserId INNER JOIN tags AS T3 ON T3.ExcerptPostId = T2.PostId WHERE T1.DisplayName = 'Community'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=640

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：Calculate the difference in view count from post posted by Mornington and view count from posts posted by Amos.
- Evidence：calculation = SUBTRACT(SUM(ViewCount where DisplayName = 'Mornington'), SUM(ViewCount where DisplayName = 'Amos'));

预测 SQL：

```sql
SELECT SUM(CASE WHEN u.DisplayName = 'Mornington' THEN p.ViewCount ELSE 0 END) - SUM(CASE WHEN u.DisplayName = 'Amos' THEN p.ViewCount ELSE 0 END) AS difference FROM posts p JOIN users u ON p.OwnerUserId = u.Id WHERE u.DisplayName IN ('Mornington', 'Amos')
```

标准 SQL：

```sql
SELECT SUM(IIF(T1.DisplayName = 'Mornington', T3.ViewCount, 0)) - SUM(IIF(T1.DisplayName = 'Amos', T3.ViewCount, 0)) AS diff FROM users AS T1 INNER JOIN postHistory AS T2 ON T1.Id = T2.UserId INNER JOIN posts AS T3 ON T3.Id = T2.PostId
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=642

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：How many posts were created on 21st July, 2010?
- Evidence：created on 21st July, 2010 refers to CreationDate BETWEEN '2010-07-21 00:00:00' and '2012-07-21 23:59:59';

预测 SQL：

```sql
SELECT COUNT(*) FROM posts WHERE CreaionDate BETWEEN '2010-07-21 00:00:00' AND '2010-07-21 23:59:59'
```

标准 SQL：

```sql
SELECT COUNT(id) FROM postHistory WHERE date(CreationDate) = '2010-07-21'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=646

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Describe the post title which got positive comments and display names of the users who posted those comments.
- Evidence：positive comments refer to Score > 60;

预测 SQL：

```sql
SELECT p.Title, COALESCE(u.DisplayName, c.UserDisplayName) AS DisplayName FROM comments c JOIN posts p ON c.PostId = p.Id LEFT JOIN users u ON c.UserId = u.Id WHERE c.Score > 60
```

标准 SQL：

```sql
SELECT T1.Title, T2.UserDisplayName FROM posts AS T1 INNER JOIN comments AS T2 ON T2.PostId = T2.Id WHERE T1.Score > 60
```

- 预测执行：成功，1 行
- 标准执行：成功，192 行

### question_id=649

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Describe the post history counts and last edit date of the post title "What is the best introductory Bayesian statistics textbook?"
- Evidence：-

预测 SQL：

```sql
SELECT COUNT(ph.Id) AS PostHistoryCount, p.LastEditDate FROM posts p JOIN postHistory ph ON ph.PostId = p.Id WHERE p.Title = 'What is the best introductory Bayesian statistics textbook?' GROUP BY p.Id
```

标准 SQL：

```sql
SELECT T1.Id, T2.LastEditDate FROM postHistory AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T2.Title = 'What is the best introductory Bayesian statistics textbook?'
```

- 预测执行：成功，1 行
- 标准执行：成功，12 行

### question_id=652

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：List the post IDs and badge names of the user Samuel in 2013.
- Evidence：Samuel refers to UserDisplayName; YEAR(CreationDate) = 2013 relates to PostId; YEAR(Date) = 2013 relates to the badge;

预测 SQL：

```sql
SELECT p.Id, b.Name FROM posts p JOIN badges b ON p.OwnerUserId = b.UserId JOIN users u ON p.OwnerUserId = u.Id WHERE u.DisplayName = 'Samuel' AND strftime('%Y', p.CreaionDate) = '2013' AND strftime('%Y', b.Date) = '2013'
```

标准 SQL：

```sql
SELECT T1.PostId, T2.Name FROM postHistory AS T1 INNER JOIN badges AS T2 ON T1.UserId = T2.UserId WHERE T1.UserDisplayName = 'Samuel' AND STRFTIME('%Y', T1.CreationDate) = '2013' AND STRFTIME('%Y', T2.Date) = '2013'
```

- 预测执行：成功，13 行
- 标准执行：成功，12 行

### question_id=656

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Describe the display name of the parent ID for child post with the highest score.
- Evidence：If the parent id is not null, the post is the child post; the highest score refers to MAX(Score);

预测 SQL：

```sql
SELECT u.DisplayName
FROM posts child
JOIN posts parent ON child.ParentId = parent.Id
JOIN users u ON parent.OwnerUserId = u.Id
WHERE child.ParentId IS NOT NULL
ORDER BY child.Score DESC
LIMIT 1
```

标准 SQL：

```sql
SELECT DisplayName FROM users WHERE Id = ( SELECT OwnerUserId FROM posts WHERE ParentId IS NOT NULL ORDER BY Score DESC LIMIT 1 )
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=672

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：Among the users located in United Kingdom, how many users whose post have a total favorite amount of 4 or more?
- Evidence：favorite amount of 4 or more refers to FavoriteCount > = 4; Location = 'United Kingdom';

预测 SQL：

```sql
SELECT COUNT(DISTINCT u.Id) FROM users u JOIN posts p ON p.OwnerUserId = u.Id WHERE u.Location = 'United Kingdom' AND p.FavoriteCount >= 4
```

标准 SQL：

```sql
SELECT COUNT(T1.Id) FROM users AS T1 INNER JOIN posts AS T2 ON T1.Id = T2.OwnerUserId WHERE T1.Location = 'United Kingdom' AND T2.FavoriteCount >= 4
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=679

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Which post has the highest score? Please give its id and title's name.
- Evidence：the highest score refers to MAX(Score); owner's name refers to DisplayName;

预测 SQL：

```sql
SELECT Id, Title FROM posts ORDER BY Score DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.Id, T2.Title FROM users AS T1 INNER JOIN posts AS T2 ON T1.Id = T2.OwnerUserId ORDER BY T2.Score DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=682

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：Which is the most valuable post in 2010? Please give its id and the owner's display name.
- Evidence：the most valuable post in 2015 refers to MAX(FavoriteCount) where year(CreationDate) = 2010;

预测 SQL：

```sql
SELECT p.Id, u.DisplayName FROM posts p JOIN users u ON p.OwnerUserId = u.Id WHERE strftime('%Y', p.CreaionDate) = '2010' ORDER BY p.FavoriteCount DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.OwnerUserId, T1.DisplayName FROM users AS T1 INNER JOIN posts AS T2 ON T1.Id = T2.OwnerUserId WHERE STRFTIME('%Y', T1.CreationDate) = '2010' ORDER BY T2.FavoriteCount DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=684

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Identify the percentage of teenage users.
- Evidence：DIVIDE(COUNT(Id where Age BETWEEN 13 and 18), COUNT(Id)) as percentage;

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN Age BETWEEN 13 AND 18 THEN 1.0 ELSE 0.0 END) AS REAL) / COUNT(Id) AS percentage FROM users
```

标准 SQL：

```sql
SELECT CAST(SUM(IIF(Age BETWEEN 13 AND 18, 1, 0)) AS REAL) * 100 / COUNT(Id) FROM users
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=686

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Identify the total number of posts with views above average.
- Evidence：views above average refer to ViewCount > AVG(ViewCount);

预测 SQL：

```sql
SELECT COUNT(*) FROM posts WHERE ViewCount > (SELECT AVG(ViewCount) FROM posts)
```

标准 SQL：

```sql
SELECT Id FROM posts WHERE ViewCount > ( SELECT AVG(ViewCount) FROM posts )
```

- 预测执行：成功，1 行
- 标准执行：成功，7689 行

### question_id=687

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：How many comments were added to the post with the highest score?
- Evidence：the highest score refers to MAX(Score);

预测 SQL：

```sql
SELECT COUNT(T1.Id) FROM comments AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T2.Score = (SELECT MAX(Score) FROM posts)
```

标准 SQL：

```sql
SELECT COUNT(T2.Id) FROM posts AS T1 INNER JOIN comments AS T2 ON T1.Id = T2.PostId GROUP BY T1.Id ORDER BY SUM(T1.Score) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=692

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：How long did it take the user, known by his or her display name 'Zolomon' to get the badge? Count from the date the user's account was created.
- Evidence：SUBTRACT(Date from stats_badges, CreationDate) where DisplayName = 'Zolomon';

预测 SQL：

```sql
SELECT julianday(b.Date) - julianday(u.CreationDate) FROM badges b JOIN users u ON b.UserId = u.Id WHERE u.DisplayName = 'Zolomon'
```

标准 SQL：

```sql
SELECT T1.Date - T2.CreationDate FROM badges AS T1 INNER JOIN users AS T2 ON T1.UserId = T2.Id WHERE T2.DisplayName = 'Zolomon'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=693

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Identify the number of posts and comments left by the user, who has the latest created user account.
- Evidence：the latest created user account refers to MAX(CreationDate);

预测 SQL：

```sql
SELECT (SELECT COUNT(*) FROM posts WHERE OwnerUserId = u.Id) AS post_count, (SELECT COUNT(*) FROM comments WHERE UserId = u.Id) AS comment_count FROM users u WHERE u.CreationDate = (SELECT MAX(CreationDate) FROM users)
```

标准 SQL：

```sql
SELECT COUNT(T2.Id) FROM users AS T1 INNER JOIN posts AS T2 ON T1.Id = T2.OwnerUserId INNER JOIN comments AS T3 ON T3.PostId = T2.Id ORDER BY T1.CreationDate DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=694

- 数据库：`codebase_community`
- 难度：`moderate`
- 问题：Provide the text of the latest 10 comments to the post with the title 'Analysing wind data with R' and the display name of the user who left it.
- Evidence：the latest comment refers to MAX(CreationDate);

预测 SQL：

```sql
SELECT c.Text, u.DisplayName FROM comments c JOIN posts p ON c.PostId = p.Id JOIN users u ON c.UserId = u.Id WHERE p.Title = 'Analysing wind data with R' ORDER BY c.CreationDate DESC LIMIT 10
```

标准 SQL：

```sql
SELECT T3.Text, T1.DisplayName FROM users AS T1 INNER JOIN posts AS T2 ON T1.Id = T2.OwnerUserId INNER JOIN comments AS T3 ON T2.Id = T3.PostId WHERE T2.Title = 'Analysing wind data with R' ORDER BY T1.CreationDate DESC LIMIT 10
```

- 预测执行：成功，10 行
- 标准执行：成功，10 行

### question_id=696

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：Count the number of posts with a tag specified as 'careers'.
- Evidence：tag specified as 'careers' refers to TagName = 'careers';

预测 SQL：

```sql
SELECT Count FROM tags WHERE TagName = 'careers'
```

标准 SQL：

```sql
SELECT COUNT(Id) FROM tags WHERE TagName = 'careers'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=701

- 数据库：`codebase_community`
- 难度：`challenging`
- 问题：Among all the posts posted by the most influential user, identify the percentage with a score above 50.
- Evidence：The higher reputation the user has the more influence; percentage = DIVIDE(COUNT(stats_posts.Id where Score > 50 and MAX(Reputation))), COUNT(stats_posts.Id where MAX(Reputation));

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN p.Score > 50 THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(p.Id) FROM posts p JOIN users u ON p.OwnerUserId = u.Id WHERE u.Reputation = (SELECT MAX(Reputation) FROM users)
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.Score > 50 THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(T1.Id) FROM users T1 INNER JOIN posts T2 ON T1.Id = T2.OwnerUserId INNER JOIN ( SELECT MAX(Reputation) AS max_reputation FROM users ) T3 ON T1.Reputation = T3.max_reputation
```

- 预测执行：成功，1 行
- 标准执行：`TIMEOUT after 300.0s`

### question_id=709

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：In comments with 0 score, how many of the posts have view count lower than 5?
- Evidence：view count lower than 5 refers to ViewCount < 5;

预测 SQL：

```sql
SELECT COUNT(T2.Id) FROM comments AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T1.Score = 0 AND T2.ViewCount < 5
```

标准 SQL：

```sql
SELECT COUNT(T1.Id) FROM comments AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T2.ViewCount < 5 AND T2.Score = 0
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=710

- 数据库：`codebase_community`
- 难度：`simple`
- 问题：In posts with 1 comment, how many of the comments have 0 score?
- Evidence：in posts with 1 comment refers to CommentCount = 1;

预测 SQL：

```sql
SELECT COUNT(T1.Id) FROM comments AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T2.CommentCount = 1 AND T1.Score = 0
```

标准 SQL：

```sql
SELECT COUNT(T1.id) FROM comments AS T1 INNER JOIN posts AS T2 ON T1.PostId = T2.Id WHERE T2.CommentCount = 1 AND T2.Score = 0
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=720

- 数据库：`superhero`
- 难度：`simple`
- 问题：Please list the full names of all the superheroes with over 15 super powers.
- Evidence：15 super powers refers to COUNT(full_name) > 15

预测 SQL：

```sql
SELECT T1.full_name FROM superhero AS T1 INNER JOIN hero_power AS T2 ON T1.id = T2.hero_id GROUP BY T1.id HAVING COUNT(T2.power_id) > 15
```

标准 SQL：

```sql
SELECT DISTINCT T1.full_name FROM superhero AS T1 INNER JOIN hero_power AS T2 ON T1.id = T2.hero_id GROUP BY T1.full_name HAVING COUNT(T2.power_id) > 15
```

- 预测执行：成功，102 行
- 标准执行：成功，71 行

### question_id=726

- 数据库：`superhero`
- 难度：`moderate`
- 问题：Rank heroes published by Marvel Comics by their height in descending order.
- Evidence：name refers to superhero_name; the tallest hero refers to MAX(height_cm); published by Marvel Comics refers to publisher_name = 'Marvel Comics'

预测 SQL：

```sql
SELECT superhero_name, RANK() OVER (ORDER BY height_cm DESC) AS rank FROM superhero JOIN publisher ON superhero.publisher_id = publisher.id WHERE publisher.publisher_name = 'Marvel Comics' ORDER BY height_cm DESC
```

标准 SQL：

```sql
SELECT superhero_name, height_cm, RANK() OVER (ORDER BY height_cm DESC) AS HeightRank FROM superhero INNER JOIN publisher ON superhero.publisher_id = publisher.id WHERE publisher.publisher_name = 'Marvel Comics'
```

- 预测执行：成功，387 行
- 标准执行：成功，387 行

### question_id=728

- 数据库：`superhero`
- 难度：`moderate`
- 问题：Rank superheroes from Marvel Comics by their eye color popularity, starting with the most common color.
- Evidence：the superheroes from Marvel Comics refers to publisher_name = 'Marvel Comics'; most common color refers to COUNT(superhero.id) DESC;

预测 SQL：

```sql
SELECT c.colour, COUNT(s.id) AS count FROM superhero s JOIN publisher p ON s.publisher_id = p.id JOIN colour c ON s.eye_colour_id = c.id WHERE p.publisher_name = 'Marvel Comics' GROUP BY c.colour ORDER BY COUNT(s.id) DESC
```

标准 SQL：

```sql
SELECT colour.colour AS EyeColor, COUNT(superhero.id) AS Count, RANK() OVER (ORDER BY COUNT(superhero.id) DESC) AS PopularityRank FROM superhero INNER JOIN colour ON superhero.eye_colour_id = colour.id INNER JOIN publisher ON superhero.publisher_id = publisher.id WHERE publisher.publisher_name = 'Marvel Comics' GROUP BY colour.colour
```

- 预测执行：成功，19 行
- 标准执行：成功，19 行

### question_id=741

- 数据库：`superhero`
- 难度：`simple`
- 问题：What is the name of the superhero that has the most powers?
- Evidence：name of the superhero refers to superhero_name; superhero that has the most powers refers to MAX(COUNT(superhero_name))

预测 SQL：

```sql
SELECT T1.superhero_name FROM superhero AS T1 INNER JOIN hero_power AS T2 ON T1.id = T2.hero_id GROUP BY T1.id ORDER BY COUNT(T2.power_id) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.superhero_name FROM superhero AS T1 INNER JOIN hero_power AS T2 ON T1.id = T2.hero_id GROUP BY T1.superhero_name ORDER BY COUNT(T2.hero_id) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=743

- 数据库：`superhero`
- 难度：`challenging`
- 问题：What is the percentage of superheroes who act in their own self-interest or make decisions based on their own moral code? Indicate how many of the said superheroes were published by Marvel Comics.
- Evidence：published by Marvel Comics refers to publisher_name = 'Marvel Comics'; superheroes who act in their own self-interest or make decisions based on their own moral code refers to alignment = 'Bad'; calculation = MULTIPLY(DIVIDE(SUM(alignment = 'Bad); count(id)), 100)

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN a.alignment = 'Bad' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(s.id) AS percentage, SUM(CASE WHEN a.alignment = 'Bad' AND p.publisher_name = 'Marvel Comics' THEN 1 ELSE 0 END) AS marvel_count FROM superhero s JOIN alignment a ON s.alignment_id = a.id LEFT JOIN publisher p ON s.publisher_id = p.id
```

标准 SQL：

```sql
SELECT (CAST(COUNT(*) AS REAL) * 100 / (SELECT COUNT(*) FROM superhero)), CAST(SUM(CASE WHEN T2.publisher_name = 'Marvel Comics' THEN 1 ELSE 0 END) AS REAL) FROM superhero AS T1 INNER JOIN publisher AS T2 ON T1.publisher_id = T2.id INNER JOIN alignment AS T3 ON T3.id = T1.alignment_id WHERE T3.alignment = 'Bad'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=744

- 数据库：`superhero`
- 难度：`challenging`
- 问题：Between DC and Marvel Comics, which publisher has published more superheroes? Find the difference in the number of superheroes they have published.
- Evidence：DC refers to publisher_name = 'DC Comics'; Marvel Comics refers to publisher_name = 'Marvel Comics'; calculation = SUBTRACT(SUM(publisher_name = 'Marvel Comics'), SUM(publisher_name = 'DC Comics'))

预测 SQL：

```sql
SELECT 'Marvel Comics' AS publisher_name, (SELECT COUNT(*) FROM superhero s JOIN publisher p ON s.publisher_id = p.id WHERE p.publisher_name = 'Marvel Comics') - (SELECT COUNT(*) FROM superhero s JOIN publisher p ON s.publisher_id = p.id WHERE p.publisher_name = 'DC Comics') AS difference
```

标准 SQL：

```sql
SELECT SUM(CASE WHEN T2.publisher_name = 'Marvel Comics' THEN 1 ELSE 0 END) - SUM(CASE WHEN T2.publisher_name = 'DC Comics' THEN 1 ELSE 0 END) FROM superhero AS T1 INNER JOIN publisher AS T2 ON T1.publisher_id = T2.id
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=772

- 数据库：`superhero`
- 难度：`challenging`
- 问题：List the eyes, hair and skin colour of all female superheroes published by Dark Horse Comics.
- Evidence：eyes refers to eye_colour_id; hair refers to hair_colour_id; skin colour refers to skin_colour_id; female superheroes refers to gender = 'Female'; published by Dark Horse Comics refers to publisher_name = 'Dark Horse Comics';

预测 SQL：

```sql
SELECT c1.colour AS eye_colour_id, c2.colour AS hair_colour_id, c3.colour AS skin_colour_id FROM superhero s JOIN gender g ON s.gender_id = g.id JOIN publisher p ON s.publisher_id = p.id JOIN colour c1 ON s.eye_colour_id = c1.id JOIN colour c2 ON s.hair_colour_id = c2.id JOIN colour c3 ON s.skin_colour_id = c3.id WHERE g.gender = 'Female' AND p.publisher_name = 'Dark Horse Comics'
```

标准 SQL：

```sql
SELECT T1.eye_colour_id, T1.hair_colour_id, T1.skin_colour_id FROM superhero AS T1 INNER JOIN publisher AS T2 ON T2.id = T1.publisher_id INNER JOIN gender AS T3 ON T3.id = T1.gender_id WHERE T2.publisher_name = 'Dark Horse Comics' AND T3.gender = 'Female'
```

- 预测执行：成功，5 行
- 标准执行：成功，5 行

### question_id=788

- 数据库：`superhero`
- 难度：`challenging`
- 问题：How many percent of female heroes were published by Marvel Comics?
- Evidence：percent = MULTIPLY(DIVIDE(SUM(gender = 'Female' WHERE publisher_name = 'Marvel Comics'), COUNT(publisher_name = 'Marvel Comics')), 100); female heroes refers to gender = 'Female'; Marvel Comics refers to publisher_name = 'Marvel Comics';

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN g.gender = 'Female' THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) AS percent FROM superhero s JOIN gender g ON s.gender_id = g.id JOIN publisher p ON s.publisher_id = p.id WHERE p.publisher_name = 'Marvel Comics'
```

标准 SQL：

```sql
SELECT CAST(COUNT(CASE WHEN T2.publisher_name = 'Marvel Comics' THEN 1 ELSE NULL END) AS REAL) * 100 / COUNT(T1.id) FROM superhero AS T1 INNER JOIN publisher AS T2 ON T1.publisher_id = T2.id INNER JOIN gender AS T3 ON T1.gender_id = T3.id WHERE T3.gender = 'Female'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=791

- 数据库：`superhero`
- 难度：`simple`
- 问题：Calculate the average height for each superhero.
- Evidence：average = DIVIDE(SUM(height_cm), COUNT(all heros));

预测 SQL：

```sql
SELECT AVG(height_cm) FROM superhero
```

标准 SQL：

```sql
SELECT CAST(SUM(height_cm) AS REAL) / COUNT(id) FROM superhero
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=802

- 数据库：`superhero`
- 难度：`simple`
- 问题：Who is the tallest superhero?
- Evidence：who refers to superhero_name; tallest superhero refers to MAX(height_cm);

预测 SQL：

```sql
SELECT superhero_name FROM superhero WHERE height_cm = (SELECT MAX(height_cm) FROM superhero)
```

标准 SQL：

```sql
SELECT superhero_name FROM superhero ORDER BY height_cm DESC LIMIT 1
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=805

- 数据库：`superhero`
- 难度：`simple`
- 问题：List the full names of superheroes with missing weight.
- Evidence：missing weight refers to weight_kg = 0 OR weight_kg = NULL;

预测 SQL：

```sql
SELECT full_name FROM superhero WHERE weight_kg IS NULL OR weight_kg = 0
```

标准 SQL：

```sql
SELECT DISTINCT full_name FROM superhero WHERE full_name IS NOT NULL AND (weight_kg IS NULL OR weight_kg = 0)
```

- 预测执行：成功，236 行
- 标准执行：成功，107 行

### question_id=832

- 数据库：`superhero`
- 难度：`simple`
- 问题：Name the tallest superhero.
- Evidence：tallest superhero refers to MAX(height_cm);

预测 SQL：

```sql
SELECT superhero_name FROM superhero WHERE height_cm = (SELECT MAX(height_cm) FROM superhero)
```

标准 SQL：

```sql
SELECT superhero_name FROM superhero ORDER BY height_cm DESC LIMIT 1
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=837

- 数据库：`superhero`
- 难度：`simple`
- 问题：Give the hero ID of superhero with the lowest attribute value.
- Evidence：lowest attribute value refers to MIN(attribute_value);

预测 SQL：

```sql
SELECT hero_id FROM hero_attribute ORDER BY attribute_value ASC LIMIT 1
```

标准 SQL：

```sql
SELECT hero_id FROM hero_attribute WHERE attribute_value = ( SELECT MIN(attribute_value) FROM hero_attribute )
```

- 预测执行：成功，1 行
- 标准执行：成功，10 行

### question_id=847

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is the surname of the driver with the best lap time in race number 19 in the second qualifying period?
- Evidence：race number refers to raceId; second qualifying period refers to q2; best lap time refers to MIN(q2);

预测 SQL：

```sql
SELECT d.surname FROM qualifying q JOIN drivers d ON q.driverId = d.driverId WHERE q.raceId = 19 AND q.q2 = (SELECT MIN(q2) FROM qualifying WHERE raceId = 19)
```

标准 SQL：

```sql
SELECT T2.surname FROM qualifying AS T1 INNER JOIN drivers AS T2 ON T2.driverId = T1.driverId WHERE T1.raceId = 19 ORDER BY T1.q2 ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=849

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Where can the introduction of the races held on Circuit de Barcelona-Catalunya be found?
- Evidence：introduction of races refers to url; Circuit de Barcelona-Catalunya is a name of circuit;

预测 SQL：

```sql
SELECT T1.url FROM races AS T1 INNER JOIN circuits AS T2 ON T1.circuitId = T2.circuitId WHERE T2.name = 'Circuit de Barcelona-Catalunya'
```

标准 SQL：

```sql
SELECT DISTINCT T1.url FROM circuits AS T1 INNER JOIN races AS T2 ON T2.circuitID = T1.circuitId WHERE T1.name = 'Circuit de Barcelona-Catalunya'
```

- 预测执行：成功，27 行
- 标准执行：成功，1 行

### question_id=851

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Please list the positions of the circuits built by the constructor Renault.
- Evidence：Renault is a name of constructor;

预测 SQL：

```sql
SELECT T1.position FROM results AS T1 INNER JOIN constructors AS T2 ON T1.constructorId = T2.constructorId WHERE T2.name = 'Renault'
```

标准 SQL：

```sql
SELECT DISTINCT T1.position FROM constructorStandings AS T1 INNER JOIN constructors AS T2 ON T2.constructorId = T1.constructorId WHERE T2.name = 'Renault'
```

- 预测执行：成功，657 行
- 标准执行：成功，18 行

### question_id=855

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Where can I find the information about the races held on Sepang International Circuit?
- Evidence：information about races refers to url;

预测 SQL：

```sql
SELECT T1.url FROM races AS T1 INNER JOIN circuits AS T2 ON T1.circuitId = T2.circuitId WHERE T2.name = 'Sepang International Circuit'
```

标准 SQL：

```sql
SELECT DISTINCT T1.url FROM circuits AS T1 INNER JOIN races AS T2 ON T2.circuitID = T1.circuitId WHERE T1.name = 'Sepang International Circuit'
```

- 预测执行：成功，19 行
- 标准执行：成功，1 行

### question_id=873

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is the actual finish time for Bruce McLaren in the race No.743?
- Evidence：race number refers to raceId;

预测 SQL：

```sql
SELECT T1.milliseconds FROM results AS T1 INNER JOIN drivers AS T2 ON T1.driverId = T2.driverId WHERE T2.forename = 'Bruce' AND T2.surname = 'McLaren' AND T1.raceId = 743
```

标准 SQL：

```sql
SELECT T2.time FROM drivers AS T1 INNER JOIN results AS T2 ON T2.driverId = T1.driverId WHERE T2.raceId = 743 AND T1.forename = 'Bruce' AND T1.surname = 'McLaren'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=879

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：For the driver who set the fastest lap speed, what is his nationality?
- Evidence：the fastest lap speed refers to (MAX) fastestLapSpeed;

预测 SQL：

```sql
SELECT T1.nationality FROM drivers AS T1 JOIN results AS T2 ON T1.driverId = T2.driverId ORDER BY CAST(T2.fastestLapSpeed AS REAL) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.nationality FROM drivers AS T1 INNER JOIN results AS T2 ON T2.driverId = T1.driverId ORDER BY T2.fastestLapSpeed DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=888

- 数据库：`formula_1`
- 难度：`simple`
- 问题：In which country was the first European Grand Prix hosted? Name the circuit and location.
- Evidence：the first refers to min(year);

预测 SQL：

```sql
SELECT c.country, c.name, c.location FROM races r JOIN circuits c ON r.circuitId = c.circuitId WHERE r.name = 'European Grand Prix' ORDER BY r.year ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.country, T1.location FROM circuits AS T1 INNER JOIN races AS T2 ON T2.circuitID = T1.circuitId WHERE T2.name = 'European Grand Prix' ORDER BY T2.year ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=889

- 数据库：`formula_1`
- 难度：`simple`
- 问题：When was the last f1 season whereby Brands Hatch hosted the British Grand Prix?
- Evidence：the last refers to max(year);

预测 SQL：

```sql
SELECT MAX(r.year) AS year FROM races r INNER JOIN circuits c ON r.circuitId = c.circuitId WHERE c.circuitRef = 'brands_hatch' AND r.name = 'British Grand Prix'
```

标准 SQL：

```sql
SELECT T2.date FROM circuits AS T1 INNER JOIN races AS T2 ON T2.circuitID = T1.circuitId WHERE T1.name = 'Brands Hatch' AND T2.name = 'British Grand Prix' ORDER BY T2.year DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=892

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：State the driver with the most points scored. Find his full name with that points.
- Evidence：the most points scored refers to max(points); Full name of the driver refers to drivers.forename and drivers.surname;

预测 SQL：

```sql
SELECT d.forename, d.surname, r.points FROM results r JOIN drivers d ON r.driverId = d.driverId WHERE r.points = (SELECT MAX(points) FROM results)
```

标准 SQL：

```sql
SELECT T3.forename, T3.surname, T2.points FROM races AS T1 INNER JOIN driverStandings AS T2 ON T2.raceId = T1.raceId INNER JOIN drivers AS T3 ON T3.driverId = T2.driverId ORDER BY T2.points DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=893

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Name the top 3 drivers and the points they scored in the 2017 Chinese Grand Prix.
- Evidence：-

预测 SQL：

```sql
SELECT d.forename, d.surname, r.points FROM results r JOIN races ra ON r.raceId = ra.raceId JOIN drivers d ON r.driverId = d.driverId WHERE ra.year = 2017 AND ra.name = 'Chinese Grand Prix' ORDER BY r.points DESC LIMIT 3
```

标准 SQL：

```sql
SELECT T3.forename, T3.surname, T2.points FROM races AS T1 INNER JOIN driverStandings AS T2 ON T2.raceId = T1.raceId INNER JOIN drivers AS T3 ON T3.driverId = T2.driverId WHERE T1.name = 'Chinese Grand Prix' AND T1.year = 2017 ORDER BY T2.points DESC LIMIT 3
```

- 预测执行：成功，3 行
- 标准执行：成功，3 行

### question_id=896

- 数据库：`formula_1`
- 难度：`challenging`
- 问题：Calculate the percentage whereby Hamilton was not at the 1st track of the the f1 circuit since 2010.
- Evidence：percentage = DIVIDE(COUNT(raceId) where surname = 'Hamilton' and position>1), (COUNT(raceId) where surname = 'Hamilton'); since 2010 refers to year >= 2010

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T1.position > 1 THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(T1.raceId) AS percentage FROM results AS T1 INNER JOIN races AS T2 ON T1.raceId = T2.raceId INNER JOIN drivers AS T3 ON T1.driverId = T3.driverId WHERE T3.surname = 'Hamilton' AND T2.year >= 2010
```

标准 SQL：

```sql
SELECT CAST(COUNT(CASE WHEN T2.position <> 1 THEN T2.position END) AS REAL) * 100 / COUNT(T2.driverStandingsId) FROM races AS T1 INNER JOIN driverStandings AS T2 ON T2.raceId = T1.raceId INNER JOIN drivers AS T3 ON T3.driverId = T2.driverId WHERE T3.surname = 'Hamilton' AND T1.year >= 2010
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=897

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：Name the driver with the most winning. Mention his nationality and what is his maximum point scores.
- Evidence：Full name of the driver refers to drivers.forename and drivers.surname; the most winning refers to MAX(COUNT(wins)); average point scores refers to MAX(points);

预测 SQL：

```sql
SELECT d.forename, d.surname, d.nationality, MAX(r.points) as max_points FROM drivers d JOIN results r ON d.driverId = r.driverId WHERE r.position = 1 GROUP BY d.driverId ORDER BY COUNT(*) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.forename, T1.surname, T1.nationality, MAX(T2.points) FROM drivers AS T1 INNER JOIN driverStandings AS T2 ON T2.driverId = T1.driverId WHERE T2.wins >= 1 GROUP BY T1.forename, T1.surname, T1.nationality ORDER BY COUNT(T2.wins) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=902

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which race was Alex Yoong in when he was in track number less than 20?
- Evidence：Alex Yoong refers to the full name of the driver; Full name of the driver refers to drivers.forename and drivers.surname;track number less than 10 refers to position < 20

预测 SQL：

```sql
SELECT r.name FROM results res JOIN races r ON res.raceId = r.raceId JOIN drivers d ON res.driverId = d.driverId WHERE d.forename = 'Alex' AND d.surname = 'Yoong' AND res.position < 20
```

标准 SQL：

```sql
SELECT T1.name FROM races AS T1 INNER JOIN driverStandings AS T2 ON T2.raceId = T1.raceId INNER JOIN drivers AS T3 ON T3.driverId = T2.driverId WHERE T3.forename = 'Alex' AND T3.surname = 'Yoong' AND T2.position < 20
```

- 预测执行：成功，6 行
- 标准执行：成功，16 行

### question_id=903

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：How many times did Michael Schumacher won from races hosted in Sepang International Circuit?
- Evidence：win from races refers to max(points)

预测 SQL：

```sql
SELECT COUNT(*) FROM results r JOIN races ra ON r.raceId = ra.raceId JOIN circuits c ON ra.circuitId = c.circuitId WHERE r.driverId = 30 AND c.name = 'Sepang International Circuit' AND r.points = (SELECT MAX(r2.points) FROM results r2 WHERE r2.raceId = r.raceId)
```

标准 SQL：

```sql
SELECT SUM(T2.wins) FROM drivers AS T1 INNER JOIN driverStandings AS T2 ON T2.driverId = T1.driverId INNER JOIN races AS T3 ON T3.raceId = T2.raceId INNER JOIN circuits AS T4 ON T4.circuitId = T3.circuitId WHERE T1.forename = 'Michael' AND T1.surname = 'Schumacher' AND T4.name = 'Sepang International Circuit'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=905

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is Eddie Irvine's average points scored in year 2000?
- Evidence：average points = AVG(points where year = 2000)

预测 SQL：

```sql
SELECT AVG(T1.points) AS avg_points FROM results AS T1 INNER JOIN races AS T2 ON T1.raceId = T2.raceId INNER JOIN drivers AS T3 ON T1.driverId = T3.driverId WHERE T3.forename = 'Eddie' AND T3.surname = 'Irvine' AND T2.year = 2000
```

标准 SQL：

```sql
SELECT AVG(T2.points) FROM drivers AS T1 INNER JOIN driverStandings AS T2 ON T2.driverId = T1.driverId INNER JOIN races AS T3 ON T3.raceId = T2.raceId WHERE T1.forename = 'Eddie' AND T1.surname = 'Irvine' AND T3.year = 2000
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=908

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is the most laps f1 races had? Name the race, year and circuit location where the races with most laps was hosted.
- Evidence：-

预测 SQL：

```sql
SELECT r.name, r.year, c.location FROM races r JOIN circuits c ON r.circuitId = c.circuitId WHERE r.raceId IN (SELECT raceId FROM results GROUP BY raceId HAVING MAX(laps) = (SELECT MAX(laps) FROM results))
```

标准 SQL：

```sql
SELECT T3.lap, T2.name, T2.year, T1.location FROM circuits AS T1 INNER JOIN races AS T2 ON T1.circuitId = T2.circuitId INNER JOIN lapTimes AS T3 ON T3.raceId = T2.raceId ORDER BY T3.lap DESC LIMIT 1
```

- 预测执行：成功，10 行
- 标准执行：成功，1 行

### question_id=915

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which country is the oldest driver from?
- Evidence：date of birth refers to drivers.dob; The larger the birthday value, the younger the person is, and vice versa;

预测 SQL：

```sql
SELECT nationality FROM drivers ORDER BY dob ASC LIMIT 1
```

标准 SQL：

```sql
SELECT nationality FROM drivers WHERE dob IS NOT NULL ORDER BY dob ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=921

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Please give more information about the Formula_1 races that used the Silverstone Circuit.
- Evidence：more information refers to url

预测 SQL：

```sql
SELECT races.url FROM races JOIN circuits ON races.circuitId = circuits.circuitId WHERE circuits.name = 'Silverstone Circuit'
```

标准 SQL：

```sql
SELECT DISTINCT T1.url FROM circuits AS T1 INNER JOIN races AS T2 ON T2.circuitID = T1.circuitId WHERE T1.name = 'Silverstone Circuit'
```

- 预测执行：成功，51 行
- 标准执行：成功，1 行

### question_id=922

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What time did the the 2010's Formula_1 race took place on the Abu Dhabi Circuit?
- Evidence：-

预测 SQL：

```sql
SELECT r.time FROM races r JOIN circuits c ON r.circuitId = c.circuitId WHERE c.circuitRef = 'yas_marina' AND r.year = 2010
```

标准 SQL：

```sql
SELECT T2.date, T2.time FROM circuits AS T1 INNER JOIN races AS T2 ON T2.circuitID = T1.circuitId WHERE T2.year = 2010 AND T2.name = 'Abu Dhabi Grand Prix'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=927

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which driver created the fastest lap speed in a Formula_1 race? Please give both his forename and surname.
- Evidence：-

预测 SQL：

```sql
SELECT d.forename, d.surname FROM results r JOIN drivers d ON r.driverId = d.driverId ORDER BY CAST(r.fastestLapSpeed AS REAL) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.forename, T1.surname FROM drivers AS T1 INNER JOIN results AS T2 ON T2.driverId = T1.driverId WHERE T2.fastestLapTime IS NOT NULL ORDER BY T2.fastestLapSpeed DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=928

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：Which driver ranked the first in the Canadian Grand Prix in 2007? Please give his reference name.
- Evidence：reference name refers to driverRef; Canadian Grand Prix refers to races.name = 'Canadian Grand Prix';

预测 SQL：

```sql
SELECT d.driverRef FROM results r JOIN races ra ON r.raceId = ra.raceId JOIN drivers d ON r.driverId = d.driverId WHERE ra.name = 'Canadian Grand Prix' AND ra.year = 2007 AND r.position = 1
```

标准 SQL：

```sql
SELECT T3.forename, T3.surname, T3.driverRef FROM races AS T1 INNER JOIN results AS T2 ON T2.raceId = T1.raceId INNER JOIN drivers AS T3 ON T3.driverId = T2.driverId WHERE T1.name = 'Canadian Grand Prix' AND T2.rank = 1 AND T1.year = 2007
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=930

- 数据库：`formula_1`
- 难度：`simple`
- 问题：In which Formula_1 race did Lewis Hamilton rank the highest?
- Evidence：rank the highest refers to min(rank); Lewis Hamilton refers to the full name of the driver; Full name of the driver refers to drivers.forename and drivers.surname;

预测 SQL：

```sql
SELECT T1.name FROM races AS T1 INNER JOIN results AS T2 ON T1.raceId = T2.raceId INNER JOIN drivers AS T3 ON T2.driverId = T3.driverId WHERE T3.forename = 'Lewis' AND T3.surname = 'Hamilton' ORDER BY T2.rank ASC LIMIT 1
```

标准 SQL：

```sql
SELECT name FROM races WHERE raceId IN ( SELECT raceId FROM results WHERE rank = 1 AND driverId = ( SELECT driverId FROM drivers WHERE forename = 'Lewis' AND surname = 'Hamilton' ) )
```

- 预测执行：成功，1 行
- 标准执行：成功，38 行

### question_id=931

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：What was the fastest lap speed among all drivers in the 2009 Spanish Grand Prix?
- Evidence：the fastest lap speed among all refers to max(fastestLapSpeed); Spanish Grand Prix refers to races.name = 'Spanish Grand Prix';

预测 SQL：

```sql
SELECT MAX(CAST(fastestLapSpeed AS REAL)) FROM results JOIN races ON results.raceId = races.raceId WHERE races.year = 2009 AND races.name = 'Spanish Grand Prix'
```

标准 SQL：

```sql
SELECT T2.fastestLapSpeed FROM races AS T1 INNER JOIN results AS T2 ON T2.raceId = T1.raceId WHERE T1.name = 'Spanish Grand Prix' AND T1.year = 2009 AND T2.fastestLapSpeed IS NOT NULL ORDER BY T2.fastestLapSpeed DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=936

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which was the fastest lap for Lewis Hamilton in the 2008 Australian Grand Prix?
- Evidence：-

预测 SQL：

```sql
SELECT lt.time FROM lapTimes lt JOIN races r ON lt.raceId = r.raceId JOIN drivers d ON lt.driverId = d.driverId WHERE r.year = 2008 AND r.name = 'Australian Grand Prix' AND d.forename = 'Lewis' AND d.surname = 'Hamilton' ORDER BY lt.milliseconds ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.fastestLap FROM results AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId INNER JOIN drivers AS T3 on T1.driverId = T3.driverId WHERE T2.name = 'Australian Grand Prix' AND T2.year = 2008 AND T3.forename = 'Lewis' AND T3.surname = 'Hamilton'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=937

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What's the finish time for the driver who ranked second in 2008's AustChineseralian Grand Prix?
- Evidence：finish time refers to time; Chinese Grand Prix refers to races.name = 'Chinese Grand Prix';

预测 SQL：

```sql
SELECT T1.time FROM results AS T1 INNER JOIN races AS T2 ON T1.raceId = T2.raceId WHERE T2.year = 2008 AND T2.name = 'Chinese Grand Prix' AND T1.position = 2
```

标准 SQL：

```sql
SELECT T1.time FROM results AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId WHERE T1.rank = 2 AND T2.name = 'Chinese Grand Prix' AND T2.year = 2008
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=943

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：What is the rate of drivers completing all the laps in the 2008 Australian Grand Prix?
- Evidence：completing all the laps refers to time is not null; rate = divide(COUNT(raceID where time is not null), COUNT(raceID))

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN res.time IS NOT NULL THEN 1 ELSE 0 END) AS REAL) / COUNT(res.resultId) AS rate FROM results res INNER JOIN races r ON res.raceId = r.raceId WHERE r.year = 2008 AND r.name = 'Australian Grand Prix'
```

标准 SQL：

```sql
SELECT CAST(SUM(IIF(T1.time IS NOT NULL, 1, 0)) AS REAL) * 100 / COUNT(T1.resultId) FROM results AS T1 INNER JOIN races AS T2 ON T1.raceId = T2.raceId WHERE T2.name = 'Australian Grand Prix' AND T2.year = 2008
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=948

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What are the maximum points of British constructors?
- Evidence：maximum points = MAX(points); British is a nationality

预测 SQL：

```sql
SELECT MAX(T1.points) FROM constructorResults AS T1 INNER JOIN constructors AS T2 ON T1.constructorId = T2.constructorId WHERE T2.nationality = 'British'
```

标准 SQL：

```sql
SELECT MAX(T1.points) FROM constructorStandings AS T1 INNER JOIN constructors AS T2 on T1.constructorId = T2.constructorId WHERE T2.nationality = 'British'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=950

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Please list the constructor names with 0 points at race 291.
- Evidence：race at 291 refers to raceID = 291;

预测 SQL：

```sql
SELECT T1.name FROM constructors AS T1 INNER JOIN constructorResults AS T2 ON T1.constructorId = T2.constructorId WHERE T2.raceId = 291 AND T2.points = 0
```

标准 SQL：

```sql
SELECT T2.name FROM constructorStandings AS T1 INNER JOIN constructors AS T2 on T1.constructorId = T2.constructorId WHERE T1.points = 0 AND T1.raceId = 291
```

- 预测执行：成功，11 行
- 标准执行：成功，6 行

### question_id=951

- 数据库：`formula_1`
- 难度：`simple`
- 问题：How many Japanese constructors have 0 points in 2 races?
- Evidence：2 races refers to COUNT(raceID) = 2; Japanese refers to constructors.nationality = 'Japanese';

预测 SQL：

```sql
SELECT COUNT(*) FROM (SELECT cr.constructorId FROM constructorResults cr JOIN constructors c ON cr.constructorId = c.constructorId WHERE c.nationality = 'Japanese' AND cr.points = 0 GROUP BY cr.constructorId HAVING COUNT(cr.raceId) = 2)
```

标准 SQL：

```sql
SELECT COUNT(T1.raceId) FROM constructorStandings AS T1 INNER JOIN constructors AS T2 on T1.constructorId = T2.constructorId WHERE T1.points = 0 AND T2.nationality = 'Japanese' GROUP BY T1.constructorId HAVING COUNT(raceId) = 2
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=952

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which constructors have been ranked 1?
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT T1.name FROM constructors AS T1 INNER JOIN constructorStandings AS T2 ON T1.constructorId = T2.constructorId WHERE T2.position = 1
```

标准 SQL：

```sql
SELECT DISTINCT T2.name FROM results AS T1 INNER JOIN constructors AS T2 on T1.constructorId = T2.constructorId WHERE T1.rank = 1
```

- 预测执行：成功，24 行
- 标准执行：成功，13 行

### question_id=955

- 数据库：`formula_1`
- 难度：`challenging`
- 问题：What is the average time in seconds of champion for each year, before year 1975?
- Evidence：only champion's finished time is represented by 'HH:MM:SS.mmm'; finished the game refers to time is not null; before year 1975 refers to year < 1975;

预测 SQL：

```sql
SELECT r.year, AVG(res.milliseconds / 1000.0) AS avg_time_seconds FROM results res JOIN races r ON res.raceId = r.raceId WHERE res.position = 1 AND r.year < 1975 AND res.milliseconds IS NOT NULL GROUP BY r.year
```

标准 SQL：

```sql
WITH time_in_seconds AS ( SELECT T2.year, T2.raceId, T1.positionOrder, CASE WHEN T1.positionOrder = 1 THEN (CAST(SUBSTR(T1.time, 1, 1) AS REAL) * 3600) + (CAST(SUBSTR(T1.time, 3, 2) AS REAL) * 60) + CAST(SUBSTR(T1.time, 6,2) AS REAL )   + CAST(SUBSTR(T1.time, 9) AS REAL)/1000 ELSE 0 END AS time_seconds FROM results AS T1 INNER JOIN races AS T2 ON T1.raceId = T2.raceId WHERE T1.time IS NOT NULL ), champion_time AS ( SELECT year, raceId, time_seconds FROM time_in_seconds WHERE positionOrder = 1 ) SELECT year, AVG(time_seconds) FROM champion_time WHERE year < 1975 GROUP BY year HAVING AVG(time_seconds) IS NOT NULL
```

- 预测执行：成功，25 行
- 标准执行：成功，25 行

### question_id=956

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which drivers born after 1975 have been ranked 2? Please give their forenames and surnames.
- Evidence：born after 1975 refers to year(dob) >1975;

预测 SQL：

```sql
SELECT DISTINCT d.forename, d.surname FROM drivers d JOIN driverStandings ds ON d.driverId = ds.driverId WHERE CAST(strftime('%Y', d.dob) AS INTEGER) > 1975 AND ds.position = 2
```

标准 SQL：

```sql
SELECT T2.forename, T2.surname FROM results AS T1 INNER JOIN drivers AS T2 on T1.driverId = T2.driverId WHERE STRFTIME('%Y', T2.dob) > '1975' AND T1.rank = 2
```

- 预测执行：成功，11 行
- 标准执行：成功，224 行

### question_id=958

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：Which driver has the fastest lap time? Please give their forenames and surnames.
- Evidence：-

预测 SQL：

```sql
SELECT d.forename, d.surname FROM lapTimes lt JOIN drivers d ON lt.driverId = d.driverId ORDER BY lt.milliseconds ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.forename, T2.surname, T1.fastestLapTime FROM results AS T1 INNER JOIN drivers AS T2 on T1.driverId = T2.driverId WHERE T1.fastestLapTime IS NOT NULL ORDER BY T1.fastestLapTime ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=963

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：How many French drivers who obtain the laptime less than 02:00.00?
- Evidence：lap time less than 02:00.00 refers to seconds < 120;

预测 SQL：

```sql
SELECT COUNT(DISTINCT T1.driverId) AS count FROM drivers AS T1 INNER JOIN lapTimes AS T2 ON T1.driverId = T2.driverId WHERE T1.nationality = 'French' AND T2.milliseconds < 120000
```

标准 SQL：

```sql
SELECT COUNT(T1.driverId) FROM drivers AS T1 INNER JOIN lapTimes AS T2 on T1.driverId = T2.driverId WHERE T1.nationality = 'French' AND (CAST(SUBSTR(T2.time, 1, 2) AS INTEGER) * 60 + CAST(SUBSTR(T2.time, 4, 2) AS INTEGER) + CAST(SUBSTR(T2.time, 7, 2) AS REAL) / 1000) < 120
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=966

- 数据库：`formula_1`
- 难度：`simple`
- 问题：How many driver participated in race ID number 18?
- Evidence：-

预测 SQL：

```sql
SELECT COUNT(driverId) FROM results WHERE raceId = 18
```

标准 SQL：

```sql
SELECT COUNT(driverId) FROM driverStandings WHERE raceId = 18
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=970

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：List out top 3 German drivers who were born from 1980-1990 and have the earliest lap time.
- Evidence：born from 1980-1990 refers to year(dob) between 1980 and 1990; earliest lap time refers to Min(time);

预测 SQL：

```sql
SELECT d.forename, d.surname FROM drivers d JOIN lapTimes lt ON d.driverId = lt.driverId WHERE d.nationality = 'German' AND CAST(strftime('%Y', d.dob) AS INTEGER) BETWEEN 1980 AND 1990 GROUP BY d.driverId ORDER BY MIN(lt.milliseconds) ASC LIMIT 3
```

标准 SQL：

```sql
SELECT T2.driverId FROM pitStops AS T1 INNER JOIN drivers AS T2 on T1.driverId = T2.driverId WHERE T2.nationality = 'German' AND STRFTIME('%Y', T2.dob) BETWEEN '1980' AND '1990' ORDER BY T1.time LIMIT 3
```

- 预测执行：成功，3 行
- 标准执行：成功，3 行

### question_id=973

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：List out top 10 Spanish drivers who were born before 1982 and have the latest lap time.
- Evidence：born before 1982 refers to year(dob) < 1982; latest lap time refers to Max(time);

预测 SQL：

```sql
SELECT T1.forename, T1.surname FROM drivers AS T1 JOIN lapTimes AS T2 ON T1.driverId = T2.driverId WHERE T1.nationality = 'Spanish' AND CAST(strftime('%Y', T1.dob) AS INTEGER) < 1982 GROUP BY T1.driverId ORDER BY MAX(T2.time) DESC LIMIT 10
```

标准 SQL：

```sql
SELECT T2.driverId FROM pitStops AS T1 INNER JOIN drivers AS T2 on T1.driverId = T2.driverId WHERE T2.nationality = 'Spanish' AND STRFTIME('%Y', T2.dob) < '1982' ORDER BY T1.time DESC LIMIT 10
```

- 预测执行：成功，3 行
- 标准执行：成功，10 行

### question_id=974

- 数据库：`formula_1`
- 难度：`simple`
- 问题：State the racing year which has the fastest lap time?
- Evidence：'has the fastest lap time?' refers to fastestLapTime has values

预测 SQL：

```sql
SELECT r.year FROM results res JOIN races r ON res.raceId = r.raceId WHERE res.fastestLapTime != '' ORDER BY res.fastestLapTime ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.year FROM results AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId WHERE T1.fastestLapTime IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，5268 行

### question_id=975

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which year has the lowest speed of lap time?
- Evidence：lowest speed of lap time refers to Max(time);

预测 SQL：

```sql
SELECT r.year FROM lapTimes lt JOIN races r ON lt.raceId = r.raceId GROUP BY r.year ORDER BY MAX(lt.milliseconds) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.year FROM lapTimes AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId ORDER BY T1.time DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=976

- 数据库：`formula_1`
- 难度：`simple`
- 问题：List the driver's ID of the top five driver, by descending order, the fastest time during the first lap of the race.
- Evidence：fastest time refers to Min(time);

预测 SQL：

```sql
SELECT driverId FROM lapTimes WHERE lap = 1 GROUP BY driverId ORDER BY MIN(milliseconds) DESC LIMIT 5
```

标准 SQL：

```sql
SELECT driverId FROM lapTimes WHERE lap = 1 ORDER BY time LIMIT 5
```

- 预测执行：成功，5 行
- 标准执行：成功，5 行

### question_id=977

- 数据库：`formula_1`
- 难度：`simple`
- 问题：From race no. 50 to 100, how many finishers have been disqualified?
- Evidence：disqualified refers to statusID = 2, finisher refers to time! = null; race no. refers to raceId; raceId > 50 and raceId < 100;

预测 SQL：

```sql
SELECT COUNT(*) FROM results WHERE raceId > 50 AND raceId < 100 AND statusId = 2
```

标准 SQL：

```sql
SELECT SUM(IIF(time IS NOT NULL, 1, 0)) FROM results WHERE statusId = 2 AND raceID < 100 AND raceId > 50
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=978

- 数据库：`formula_1`
- 难度：`simple`
- 问题：How many times the circuits were held in Austria? Please give their location and coordinates.
- Evidence：location coordinates refers to (lat,lng); Austria refers to country = 'Austria';

预测 SQL：

```sql
SELECT COUNT(races.raceId) AS count, circuits.location, circuits.lat, circuits.lng FROM circuits JOIN races ON circuits.circuitId = races.circuitId WHERE circuits.country = 'Austria' GROUP BY circuits.circuitId
```

标准 SQL：

```sql
SELECT DISTINCT location, lat, lng FROM circuits WHERE country = 'Austria'
```

- 预测执行：成功，3 行
- 标准执行：成功，2 行

### question_id=979

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What race number has the most finishers?
- Evidence：finisher refers to time is not null;

预测 SQL：

```sql
SELECT races.raceId FROM results JOIN races ON results.raceId = races.raceId WHERE results.time IS NOT NULL GROUP BY races.raceId ORDER BY COUNT(*) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT raceId FROM results GROUP BY raceId ORDER BY COUNT(time IS NOT NULL) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=983

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which of the Italian constructor got the highest point to date? Give its introduction website?
- Evidence：introduction website refers to url; Italian is a nationality

预测 SQL：

```sql
SELECT c.name, c.url FROM constructors c JOIN constructorResults cr ON c.constructorId = cr.constructorId WHERE c.nationality = 'Italian' GROUP BY c.constructorId ORDER BY SUM(cr.points) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.url FROM constructors AS T1 INNER JOIN constructorStandings AS T2 on T1.constructorId = T2.constructorId WHERE T1.nationality = 'Italian' ORDER BY T2.points DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=984

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is the website of the constructor who tallied the most total wins.
- Evidence：introduction website refers to url;

预测 SQL：

```sql
SELECT T1.url FROM constructors AS T1 JOIN constructorStandings AS T2 ON T1.constructorId = T2.constructorId GROUP BY T1.constructorId ORDER BY SUM(T2.wins) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.url FROM constructors AS T1 INNER JOIN constructorStandings AS T2 on T1.constructorId = T2.constructorId ORDER BY T2.wins DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=985

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Among the drivers who participated in the French Grand Prix, who has the slowest time in the 3rd lap.
- Evidence：slowest time refers to Max(time);

预测 SQL：

```sql
SELECT d.forename, d.surname FROM lapTimes lt JOIN drivers d ON lt.driverId = d.driverId JOIN races r ON lt.raceId = r.raceId WHERE r.name = 'French Grand Prix' AND lt.lap = 3 ORDER BY lt.milliseconds DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.driverId FROM lapTimes AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId WHERE T2.name = 'French Grand Prix' AND T1.lap = 3 ORDER BY T1.time DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=986

- 数据库：`formula_1`
- 难度：`simple`
- 问题：In which race did the fastest 1st lap time was recorded? Please indicate the time in milliseconds.
- Evidence：fastest refers to Min(time);

预测 SQL：

```sql
SELECT T1.name, T2.milliseconds FROM races AS T1 INNER JOIN lapTimes AS T2 ON T1.raceId = T2.raceId WHERE T2.lap = 1 ORDER BY T2.milliseconds ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.milliseconds FROM lapTimes AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId WHERE T1.lap = 1 ORDER BY T1.time LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=987

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is the average fastest lap time of the top 10 drivers in the 2006 United States Grand Prix?
- Evidence：top 10 refers to rank <11; AVG(fastestLapTime);

预测 SQL：

```sql
SELECT AVG(CAST(SUBSTR(r.fastestLapTime, 1, INSTR(r.fastestLapTime, ':') - 1) AS REAL) * 60 + CAST(SUBSTR(r.fastestLapTime, INSTR(r.fastestLapTime, ':') + 1) AS REAL)) FROM results r JOIN races ra ON r.raceId = ra.raceId WHERE ra.year = 2006 AND ra.name = 'United States Grand Prix' AND r.rank IS NOT NULL AND r.rank < 11
```

标准 SQL：

```sql
SELECT AVG(T1.fastestLapTime) FROM results AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId WHERE T1.rank < 11 AND T2.year = 2006 AND T2.name = 'United States Grand Prix'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=989

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：Who is the champion of the Canadian Grand Prix in 2008? Indicate his finish time.
- Evidence：Only the time of the champion shows in the format of "hour: minutes: seconds.millionsecond";

预测 SQL：

```sql
SELECT d.forename, d.surname, r.time FROM results r JOIN races ra ON r.raceId = ra.raceId JOIN drivers d ON r.driverId = d.driverId WHERE ra.year = 2008 AND ra.name = 'Canadian Grand Prix' AND r.position = 1
```

标准 SQL：

```sql
SELECT T1.time FROM results AS T1 INNER JOIN races AS T2 ON T1.raceId = T2.raceId WHERE T2.name = 'Canadian Grand Prix' AND T2.year = 2008 AND T1.time LIKE '_:%:__.___'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=992

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：Find the full name, Wiki Pedia page link, and date of birth of German drivers born between 1971 and 1985. List it in descending order of date of birth.
- Evidence：FFull name refers to forname+surname; Nationality refers to German; Date of birth refers to dob; year(dob) BETWEEN '1971' AND '1985'

预测 SQL：

```sql
SELECT forename || ' ' || surname AS fullname, url, dob FROM drivers WHERE nationality = 'German' AND CAST(SUBSTR(dob, 1, 4) AS INTEGER) BETWEEN 1971 AND 1985 ORDER BY dob DESC
```

标准 SQL：

```sql
SELECT forename, surname, url, dob FROM drivers WHERE nationality = 'German' AND STRFTIME('%Y', dob) BETWEEN '1971' AND '1985' ORDER BY dob DESC
```

- 预测执行：成功，7 行
- 标准执行：成功，7 行

### question_id=993

- 数据库：`formula_1`
- 难度：`simple`
- 问题：In which location does the Hungaroring circuit located? Also, find the country and coordinates of this circuit?
- Evidence：coordinates expressed in latitude and longitude refers to (lat, lng)

预测 SQL：

```sql
SELECT location, country, lat, lng FROM circuits WHERE name LIKE '%Hungaroring%'
```

标准 SQL：

```sql
SELECT country, lat, lng FROM circuits WHERE name = 'Hungaroring'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=995

- 数据库：`formula_1`
- 难度：`moderate`
- 问题：What is the average score of Lewis Hamilton among all the Turkish Grand Prix?
- Evidence：Average score = AVG(points)

预测 SQL：

```sql
SELECT AVG(T1.points) FROM results AS T1 INNER JOIN drivers AS T2 ON T1.driverId = T2.driverId INNER JOIN races AS T3 ON T1.raceId = T3.raceId WHERE T2.forename = 'Lewis' AND T2.surname = 'Hamilton' AND T3.name = 'Turkish Grand Prix'
```

标准 SQL：

```sql
SELECT AVG(T2.points) FROM drivers AS T1 INNER JOIN driverStandings AS T2 ON T1.driverId = T2.driverId INNER JOIN races AS T3 ON T3.raceId = T2.raceId WHERE T1.forename = 'Lewis' AND T1.surname = 'Hamilton' AND T3.name = 'Turkish Grand Prix'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=996

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is the annual average number of races held during the first 10 years of the 21st century?
- Evidence：races in date between '2000-01-01' and '2010-12-31'

预测 SQL：

```sql
SELECT CAST(COUNT(*) AS REAL) / COUNT(DISTINCT year) AS avg_races_per_year FROM races WHERE date BETWEEN '2000-01-01' AND '2010-12-31'
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN year BETWEEN 2000 AND 2010 THEN 1 ELSE 0 END) AS REAL) / 10 FROM races WHERE date BETWEEN '2000-01-01' AND '2010-12-31'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=998

- 数据库：`formula_1`
- 难度：`simple`
- 问题：In terms of number of points acquired, how many victories did the driver who ranked 91st acquired?
- Evidence：victories refer to wins; 91st refers to points  

预测 SQL：

```sql
SELECT DISTINCT wins FROM driverStandings WHERE position = 91
```

标准 SQL：

```sql
SELECT SUM(CASE WHEN points = 91 THEN wins ELSE 0 END) FROM driverStandings
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1000

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Which racetrack hosted the most recent race? Indicate the full location.
- Evidence：full location refers to location+country; most recent race = MAX(date)  

预测 SQL：

```sql
SELECT c.name, c.location || c.country AS "location || country" FROM races r JOIN circuits c ON r.circuitId = c.circuitId ORDER BY r.date DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.location FROM circuits AS T1 INNER JOIN races AS T2 ON T1.circuitId = T2.circuitId ORDER BY T2.date DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1004

- 数据库：`formula_1`
- 难度：`simple`
- 问题：How many wins was achieved by the oldest racer? Indicate his/her full name.
- Evidence：oldest racer refers to MIN(dob); full name refers to forename, surname.

预测 SQL：

```sql
SELECT (SELECT COUNT(*) FROM results WHERE driverId = T1.driverId AND position = 1) AS count, T1.forename, T1.surname FROM drivers AS T1 WHERE T1.dob = (SELECT MIN(dob) FROM drivers)
```

标准 SQL：

```sql
SELECT SUM(T1.wins),T2.forename, T2.surname FROM driverStandings AS T1 INNER JOIN drivers AS T2 on T1.driverId = T2.driverId ORDER BY T2.dob ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1005

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What was the longest time a driver had ever spent at a pit stop?
- Evidence：longest time spent at pitstop refers to MAX(duration)

预测 SQL：

```sql
SELECT MAX(CAST(duration AS REAL)) AS duration FROM pitStops
```

标准 SQL：

```sql
SELECT duration FROM pitStops ORDER BY duration DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1006

- 数据库：`formula_1`
- 难度：`challenging`
- 问题：Among all the lap records set on various circuits, what is the time for the fastest one?
- Evidence：-

预测 SQL：

```sql
SELECT time FROM lapTimes ORDER BY milliseconds ASC LIMIT 1
```

标准 SQL：

```sql
SELECT time FROM lapTimes ORDER BY (CASE WHEN INSTR(time, ':') <> INSTR(SUBSTR(time, INSTR(time, ':') + 1), ':') + INSTR(time, ':') THEN CAST(SUBSTR(time, 1, INSTR(time, ':') - 1) AS REAL) * 3600 ELSE 0 END) + (CAST(SUBSTR(time, INSTR(time, ':') - 2 * (INSTR(time, ':') = INSTR(SUBSTR(time, INSTR(time, ':') + 1), ':') + INSTR(time, ':')), INSTR(time, ':') - 1) AS REAL) * 60) + (CAST(SUBSTR(time, INSTR(time, ':') + 1, INSTR(time, '.') - INSTR(time, ':') - 1) AS REAL)) + (CAST(SUBSTR(time, INSTR(time, '.') + 1) AS REAL) / 1000) ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1009

- 数据库：`formula_1`
- 难度：`simple`
- 问题：Please list the time each driver spent at the pit stop during the 2011 Australian Grand Prix.
- Evidence：time spent at pit stop refers to duration

预测 SQL：

```sql
SELECT d.forename, d.surname, ps.duration FROM pitStops ps JOIN races r ON ps.raceId = r.raceId JOIN drivers d ON ps.driverId = d.driverId WHERE r.year = 2011 AND r.name = 'Australian Grand Prix'
```

标准 SQL：

```sql
SELECT T1.duration FROM pitStops AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId WHERE T2.year = 2011 AND T2.name = 'Australian Grand Prix'
```

- 预测执行：成功，45 行
- 标准执行：成功，45 行

### question_id=1010

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What is the lap record set by Lewis Hamilton in a Formula_1 race?
- Evidence：lap recod means the fastest time recorded which refers to time

预测 SQL：

```sql
SELECT T1.time FROM lapTimes AS T1 INNER JOIN drivers AS T2 ON T1.driverId = T2.driverId WHERE T2.forename = 'Lewis' AND T2.surname = 'Hamilton' ORDER BY T1.milliseconds ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.time FROM lapTimes AS T1 INNER JOIN drivers AS T2 on T1.driverId = T2.driverId WHERE T2.forename = 'Lewis' AND T2.surname = 'Hamilton'
```

- 预测执行：成功，1 行
- 标准执行：成功，11340 行

### question_id=1011

- 数据库：`formula_1`
- 难度：`challenging`
- 问题：Which top 20 driver created the shortest lap time ever record in a Formula_1 race? Please give them full names.
- Evidence：shortest lap time refers to MIN(time); the time format for the shortest lap time is 'MM:SS.mmm' or 'M:SS.mmm'; full name of the driver refers to forename, surname

预测 SQL：

```sql
SELECT T1.forename, T1.surname FROM drivers AS T1 JOIN lapTimes AS T2 ON T1.driverId = T2.driverId ORDER BY T2.milliseconds ASC LIMIT 20
```

标准 SQL：

```sql
WITH lap_times_in_seconds AS (SELECT driverId, (CASE WHEN SUBSTR(time, 1, INSTR(time, ':') - 1) <> '' THEN CAST(SUBSTR(time, 1, INSTR(time, ':') - 1) AS REAL) * 60 ELSE 0 END + CASE WHEN SUBSTR(time, INSTR(time, ':') + 1, INSTR(time, '.') - INSTR(time, ':') - 1) <> '' THEN CAST(SUBSTR(time, INSTR(time, ':') + 1, INSTR(time, '.') - INSTR(time, ':') - 1) AS REAL) ELSE 0 END + CASE WHEN SUBSTR(time, INSTR(time, '.') + 1) <> '' THEN CAST(SUBSTR(time, INSTR(time, '.') + 1) AS REAL) / 1000 ELSE 0 END) AS time_in_seconds FROM lapTimes) SELECT T2.forename, T2.surname, T1.driverId FROM (SELECT driverId, MIN(time_in_seconds) AS min_time_in_seconds FROM lap_times_in_seconds GROUP BY driverId) AS T1 INNER JOIN drivers AS T2 ON T1.driverId = T2.driverId ORDER BY T1.min_time_in_seconds ASC LIMIT 20
```

- 预测执行：成功，20 行
- 标准执行：成功，20 行

### question_id=1012

- 数据库：`formula_1`
- 难度：`simple`
- 问题：What was the position of the circuits during Lewis Hamilton's fastest lap in a Formula_1 race?
- Evidence：fastest lap refers to MIN(time)

预测 SQL：

```sql
SELECT T1.position FROM lapTimes AS T1 INNER JOIN drivers AS T2 ON T1.driverId = T2.driverId WHERE T2.forename = 'Lewis' AND T2.surname = 'Hamilton' ORDER BY T1.milliseconds ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.position FROM lapTimes AS T1 INNER JOIN drivers AS T2 on T1.driverId = T2.driverId WHERE T2.forename = 'Lewis' AND T2.surname = 'Hamilton' ORDER BY T1.time ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1014

- 数据库：`formula_1`
- 难度：`challenging`
- 问题：Please list the lap records for the circuits in Italy.
- Evidence：lap record means the fastest time recorded which refers to time

预测 SQL：

```sql
SELECT c.name, lt.time FROM circuits c JOIN races r ON c.circuitId = r.circuitId JOIN lapTimes lt ON r.raceId = lt.raceId WHERE c.country = 'Italy' AND lt.milliseconds = ( SELECT MIN(lt2.milliseconds) FROM lapTimes lt2 JOIN races r2 ON lt2.raceId = r2.raceId WHERE r2.circuitId = c.circuitId )
```

标准 SQL：

```sql
WITH fastest_lap_times AS (SELECT T1.raceId, T1.FastestLapTime, (CAST(SUBSTR(T1.FastestLapTime, 1, INSTR(T1.FastestLapTime, ':') - 1) AS REAL) * 60) + (CAST(SUBSTR(T1.FastestLapTime, INSTR(T1.FastestLapTime, ':') + 1, INSTR(T1.FastestLapTime, '.') - INSTR(T1.FastestLapTime, ':') - 1) AS REAL)) + (CAST(SUBSTR(T1.FastestLapTime, INSTR(T1.FastestLapTime, '.') + 1) AS REAL) / 1000) as time_in_seconds FROM results AS T1 WHERE T1.FastestLapTime IS NOT NULL ) SELECT T1.FastestLapTime as lap_record FROM results AS T1 INNER JOIN races AS T2 on T1.raceId = T2.raceId INNER JOIN circuits AS T3 on T2.circuitId = T3.circuitId INNER JOIN (SELECT MIN(fastest_lap_times.time_in_seconds) as min_time_in_seconds FROM fastest_lap_times INNER JOIN races AS T2 on fastest_lap_times.raceId = T2.raceId INNER JOIN circuits AS T3 on T2.circuitId = T3.circuitId WHERE T3.country = 'Italy' ) AS T4 ON (CAST(SUBSTR(T1.FastestLapTime, 1, INSTR(T1.FastestLapTime, ':') - 1) AS REAL) * 60) + (CAST(SUBSTR(T1.FastestLapTime, INSTR(T1.FastestLapTime, ':') + 1, INSTR(T1.FastestLapTime, '.') - INSTR(T1.FastestLapTime, ':') - 1) AS REAL)) + (CAST(SUBSTR(T1.FastestLapTime, INSTR(T1.FastestLapTime, '.') + 1) AS REAL) / 1000) = T4.min_time_in_seconds LIMIT 1
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=1021

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：What is the height of the tallest player? Indicate his name.
- Evidence：tallest player refers to MAX(height);

预测 SQL：

```sql
SELECT height, player_name FROM Player ORDER BY height DESC LIMIT 1
```

标准 SQL：

```sql
SELECT player_name FROM Player ORDER BY height DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1023

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Among the players with an overall rating between 60 to 65, how many players whose going to be in all of your attack moves instead of defensing?
- Evidence：overall_rating > = 60 AND overall_rating < 65; players whose going to be in all of your attack moves instead of defensing refers to defensive_work_rate = 'low';

预测 SQL：

```sql
SELECT count(distinct player_api_id) FROM Player_Attributes WHERE overall_rating >= 60 AND overall_rating < 65 AND defensive_work_rate = 'low'
```

标准 SQL：

```sql
SELECT COUNT(id) FROM Player_Attributes WHERE overall_rating BETWEEN 60 AND 65 AND defensive_work_rate = 'low'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1024

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：Who are the top 5 players who perform better in crossing actions? Indicate their player id.
- Evidence：perform better in crossing actions refers to MAX(crossing)

预测 SQL：

```sql
SELECT P.player_name, P.player_api_id FROM Player_Attributes PA JOIN Player P ON PA.player_api_id = P.player_api_id GROUP BY PA.player_api_id ORDER BY MAX(PA.crossing) DESC LIMIT 5
```

标准 SQL：

```sql
SELECT id FROM Player_Attributes ORDER BY crossing DESC LIMIT 5
```

- 预测执行：成功，5 行
- 标准执行：成功，5 行

### question_id=1026

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Which home team had lost the fewest matches in the 2016 season?
- Evidence：home team lost the matches refers to SUBTRACT(home_team_goal, away_team_goal) < 0; 2016 season refers to season = '2015/2016';

预测 SQL：

```sql
SELECT T.team_long_name FROM Match M JOIN Team T ON M.home_team_api_id = T.team_api_id WHERE M.season = '2015/2016' GROUP BY M.home_team_api_id ORDER BY SUM(CASE WHEN M.home_team_goal < M.away_team_goal THEN 1 ELSE 0 END) ASC LIMIT 1
```

标准 SQL：

```sql
SELECT teamDetails.team_long_name FROM Match AS matchData INNER JOIN Team AS teamDetails ON matchData.home_team_api_id = teamDetails.team_api_id WHERE matchData.season = '2015/2016' AND matchData.home_team_goal - matchData.away_team_goal < 0 GROUP BY matchData.home_team_api_id ORDER BY COUNT(*) ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1027

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：Indicate the full names of the top 10 players with the highest number of penalties.
- Evidence：full name refers to player_name; players with highest number of penalties refers to MAX(penalties);

预测 SQL：

```sql
SELECT p.player_name FROM Player p JOIN Player_Attributes pa ON p.player_api_id = pa.player_api_id GROUP BY p.player_api_id ORDER BY MAX(pa.penalties) DESC LIMIT 10
```

标准 SQL：

```sql
SELECT t2.player_name FROM Player_Attributes AS t1 INNER JOIN Player AS t2 ON t1.id = t2.id ORDER BY t1.penalties DESC LIMIT 10
```

- 预测执行：成功，10 行
- 标准执行：成功，10 行

### question_id=1029

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：What are the speed in which attacks are put together of the top 4 teams with the highest build Up Play Speed?
- Evidence：speed in which attacks are put together refers to buildUpPlaySpeed;highest build up play speed refers to MAX(buildUpPlaySpeed)

预测 SQL：

```sql
SELECT buildUpPlaySpeed FROM Team_Attributes ORDER BY buildUpPlaySpeed DESC LIMIT 4
```

标准 SQL：

```sql
SELECT t1.buildUpPlaySpeed FROM Team_Attributes AS t1 INNER JOIN Team AS t2 ON t1.team_api_id = t2.team_api_id ORDER BY t1.buildUpPlaySpeed ASC LIMIT 4
```

- 预测执行：成功，4 行
- 标准执行：成功，4 行

### question_id=1032

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Give the name of the league with the highest matches of all time and how many matches were played in the said league.
- Evidence： league with highest matches of all time refers to MAX(COUNT(league_id));

预测 SQL：

```sql
SELECT L.name, COUNT(M.id) AS match_count FROM Match M JOIN League L ON M.league_id = L.id GROUP BY L.id ORDER BY match_count DESC LIMIT 1
```

标准 SQL：

```sql
SELECT t2.name, t1.max_count FROM League AS t2 JOIN (SELECT league_id, MAX(cnt) AS max_count FROM (SELECT league_id, COUNT(id) AS cnt FROM Match GROUP BY league_id) AS subquery) AS t1 ON t1.league_id = t2.id
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1034

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：List the players' api id who had the highest above average overall ratings in 2010.
- Evidence：highest above average overall ratings refers to MAX(overall_rating); in 2010 refers to substr(date,1,4) = '2010';

预测 SQL：

```sql
SELECT player_api_id FROM Player_Attributes WHERE date LIKE '2010%' AND overall_rating = (SELECT MAX(overall_rating) FROM Player_Attributes WHERE date LIKE '2010%')
```

标准 SQL：

```sql
SELECT player_api_id FROM Player_Attributes WHERE SUBSTR(`date`, 1, 4) = '2010' ORDER BY overall_rating DESC LIMIT 1
```

- 预测执行：成功，3 行
- 标准执行：成功，1 行

### question_id=1041

- 数据库：`european_football_2`
- 难度：`challenging`
- 问题：For the teams with normal build-up play dribbling class in 2014, List the names of the teams with less than average chance creation passing, in descending order of chance creation passing.
- Evidence：normal build-up play dribbling class refers to buildUpPlayDribblingClass = 'Normal'; in 2014 refers to date > = '2014-01-01 00:00:00' AND date < = '2014-01-31 00:00:00'; names of the teams refers to team_long_name; less than average chance creation passing = DIVIDE(SUM(chanceCreationPassing), COUNT(id)) > chanceCreationPassing;

预测 SQL：

```sql
WITH filtered AS ( SELECT T.team_long_name, TA.chanceCreationPassing, TA.id FROM Team T JOIN Team_Attributes TA ON T.team_api_id = TA.team_api_id WHERE TA.buildUpPlayDribblingClass = 'Normal' AND TA.date >= '2014-01-01 00:00:00' AND TA.date <= '2014-12-31 23:59:59' ) SELECT team_long_name FROM filtered WHERE chanceCreationPassing < (SELECT CAST(SUM(chanceCreationPassing) AS REAL) / COUNT(id) FROM filtered) ORDER BY chanceCreationPassing DESC
```

标准 SQL：

```sql
SELECT t3.team_long_name FROM Team AS t3 INNER JOIN Team_Attributes AS t4 ON t3.team_api_id = t4.team_api_id WHERE t4.buildUpPlayDribblingClass = 'Normal' AND t4.chanceCreationPassing < ( SELECT CAST(SUM(t2.chanceCreationPassing) AS REAL) / COUNT(t1.id) FROM Team AS t1 INNER JOIN Team_Attributes AS t2 ON t1.team_api_id = t2.team_api_id WHERE t2.buildUpPlayDribblingClass = 'Normal' AND SUBSTR(t2.`date`, 1, 4) = '2014') ORDER BY t4.chanceCreationPassing DESC
```

- 预测执行：成功，106 行
- 标准执行：成功，220 行

### question_id=1058

- 数据库：`european_football_2`
- 难度：`challenging`
- 问题：Who has the highest average finishing rate between the highest and shortest football player?
- Evidence：finishing rate refers to finishing; highest average finishing rate = MAX(AVG(finishing)); highest football player refers to MAX(height); shortest football player refers to MIN(height);

预测 SQL：

```sql
SELECT P.player_name FROM Player P JOIN Player_Attributes PA ON P.player_api_id = PA.player_api_id WHERE P.height = (SELECT MAX(height) FROM Player) OR P.height = (SELECT MIN(height) FROM Player) GROUP BY P.player_api_id, P.player_name ORDER BY AVG(PA.finishing) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT A FROM ( SELECT AVG(finishing) result, 'Max' A FROM Player AS T1 INNER JOIN Player_Attributes AS T2 ON T1.player_api_id = T2.player_api_id WHERE T1.height = ( SELECT MAX(height) FROM Player ) UNION SELECT AVG(finishing) result, 'Min' A FROM Player AS T1 INNER JOIN Player_Attributes AS T2 ON T1.player_api_id = T2.player_api_id WHERE T1.height = ( SELECT MIN(height) FROM Player ) ) ORDER BY result DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1060

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：How many players were born after 1990?
- Evidence：born after 1990 refers to strftime('%Y', birthday) = '1990';

预测 SQL：

```sql
SELECT count(*) FROM Player WHERE strftime('%Y', birthday) = '1990'
```

标准 SQL：

```sql
SELECT COUNT(id) FROM Player WHERE STRFTIME('%Y', birthday) > '1990'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1064

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：List out of players whose preferred foot is left.
- Evidence：preferred_foot = 'left';

预测 SQL：

```sql
SELECT DISTINCT T1.player_name FROM Player AS T1 INNER JOIN Player_Attributes AS T2 ON T1.player_api_id = T2.player_api_id WHERE T2.preferred_foot = 'left'
```

标准 SQL：

```sql
SELECT DISTINCT t1.id, t1.player_name FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_api_id = t2.player_api_id WHERE t2.preferred_foot = 'left'
```

- 预测执行：成功，3184 行
- 标准执行：成功，3202 行

### question_id=1085

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Which of these players performs the best in crossing actions, Alexis, Ariel Borysiuk or Arouna Kone?
- Evidence：player who perform best in crossing actions refers to MAX(crossing);

预测 SQL：

```sql
SELECT p.player_name FROM Player p JOIN Player_Attributes pa ON p.player_api_id = pa.player_api_id WHERE p.player_name IN ('Alexis', 'Ariel Borysiuk', 'Arouna Kone') GROUP BY p.player_name ORDER BY MAX(pa.crossing) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT t1.player_name, t2.crossing FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_api_id = t2.player_api_id WHERE t1.player_name IN ('Alexis', 'Ariel Borysiuk', 'Arouna Kone') ORDER BY t2.crossing DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1086

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：What's the heading accuracy of Ariel Borysiuk?
- Evidence：-

预测 SQL：

```sql
SELECT pa.heading_accuracy FROM Player p JOIN Player_Attributes pa ON p.player_api_id = pa.player_api_id WHERE p.player_name = 'Ariel Borysiuk' ORDER BY pa.date DESC LIMIT 1
```

标准 SQL：

```sql
SELECT t2.heading_accuracy FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_api_id = t2.player_api_id WHERE t1.player_name = 'Ariel Borysiuk'
```

- 预测执行：成功，1 行
- 标准执行：成功，24 行

### question_id=1087

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：Among the players whose height is over 180, how many of them have a volley score of over 70?
- Evidence：height > 180; volley score refers to volleys; volleys > 70;

预测 SQL：

```sql
SELECT COUNT(T1.player_api_id) FROM Player AS T1 INNER JOIN Player_Attributes AS T2 ON T1.player_api_id = T2.player_api_id WHERE T1.height > 180 AND T2.volleys > 70
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT t1.id) FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_api_id = t2.player_api_id WHERE t1.height > 180 AND t2.volleys > 70
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1092

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：Give the name of the league had the most matches in the 2008/2009 season?
- Evidence：league that had the most matches in the 2008/2009 season refers to MAX(league_name WHERE season = '2008/2009');

预测 SQL：

```sql
SELECT League.name FROM Match JOIN League ON Match.league_id = League.id WHERE Match.season = '2008/2009' GROUP BY Match.league_id ORDER BY COUNT(*) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT t1.name FROM League AS t1 JOIN Match AS t2 ON t1.id = t2.league_id WHERE t2.season = '2008/2009' GROUP BY t1.name HAVING COUNT(t2.id) = (SELECT MAX(match_count) FROM (SELECT COUNT(t2.id) AS match_count FROM Match AS t2 WHERE t2.season = '2008/2009' GROUP BY t2.league_id))
```

- 预测执行：成功，1 行
- 标准执行：成功，4 行

### question_id=1093

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：What is the average overall rating of the players born before the year 1986?
- Evidence：average overall rating = DIVIDE(SUM(overall_rating), COUNT(id)); born before the year 1986 refers to strftime('%Y', birthday) < '1986';

预测 SQL：

```sql
SELECT CAST(SUM(pa.overall_rating) AS REAL) / COUNT(pa.id) AS avg_overall_rating FROM Player_Attributes pa JOIN Player p ON pa.player_api_id = p.player_api_id WHERE strftime('%Y', p.birthday) < '1986'
```

标准 SQL：

```sql
SELECT SUM(t2.overall_rating) / COUNT(t1.id) FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_api_id = t2.player_api_id WHERE SUBSTR(t1.birthday, 1, 4) < '1986'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1094

- 数据库：`european_football_2`
- 难度：`challenging`
- 问题：How much higher in percentage is Ariel Borysiuk's overall rating than that of Paulin Puel?
- Evidence：how much higher in percentage = MULTIPLY(DIVIDE(SUBTRACT(overall_rating WHERE player_name = 'Ariel Borysiuk', overall_rating WHERE player_name = 'Paulin Puel'), overall_rating WHERE player_name = 'Paulin Puel'), 100);

预测 SQL：

```sql
SELECT CAST((AVG(CASE WHEN p.player_name = 'Ariel Borysiuk' THEN pa.overall_rating END) - AVG(CASE WHEN p.player_name = 'Paulin Puel' THEN pa.overall_rating END)) * 100.0 / AVG(CASE WHEN p.player_name = 'Paulin Puel' THEN pa.overall_rating END) AS REAL) AS percentage_difference FROM Player p JOIN Player_Attributes pa ON p.player_api_id = pa.player_api_id WHERE p.player_name IN ('Ariel Borysiuk', 'Paulin Puel')
```

标准 SQL：

```sql
SELECT (SUM(CASE WHEN t1.player_name = 'Ariel Borysiuk' THEN t2.overall_rating ELSE 0 END) * 1.0 - SUM(CASE WHEN t1.player_name = 'Paulin Puel' THEN t2.overall_rating ELSE 0 END)) * 100 / SUM(CASE WHEN t1.player_name = 'Paulin Puel' THEN t2.overall_rating ELSE 0 END) FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_api_id = t2.player_api_id
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1107

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：When was the first time did Kevin Constant have his highest crossing score? Give the date.
- Evidence：Kevin Constant refers to player_name = 'Kevin Constant'; highest crossing score refers to MAX(crossing)

预测 SQL：

```sql
SELECT pa.date FROM Player_Attributes pa JOIN Player p ON pa.player_api_id = p.player_api_id WHERE p.player_name = 'Kevin Constant' ORDER BY pa.crossing DESC, pa.date ASC LIMIT 1
```

标准 SQL：

```sql
SELECT `date` FROM ( SELECT t2.crossing, t2.`date` FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_fifa_api_id = t2.player_fifa_api_id WHERE t1.player_name = 'Kevin Constant' ORDER BY t2.crossing DESC) ORDER BY date DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1113

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：For the team "Hannover 96", what was its defence aggression class on 2015/9/10?
- Evidence："Hannover 96" refers to team_long_name = 'Hannover 96'; on 2015/9/10 refers to date LIKE '2015-09-10%';

预测 SQL：

```sql
SELECT TA.defenceAggressionClass FROM Team T JOIN Team_Attributes TA ON T.team_api_id = TA.team_api_id WHERE T.team_long_name = 'Hannover 96' AND TA.date LIKE '2015-09-10%'
```

标准 SQL：

```sql
SELECT t2.chanceCreationShootingClass FROM Team AS t1 INNER JOIN Team_Attributes AS t2 ON t1.team_api_id = t2.team_api_id WHERE t1.team_long_name = 'Hannover 96' AND t2.`date` LIKE '2015-09-10%'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1118

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：List down the name of players who are 35 years old and above.
- Evidence：35 years old and above refers to datetime(CURRENT_TIMESTAMP,'localtime') - datetime(birthday) > 34

预测 SQL：

```sql
SELECT player_name FROM Player WHERE datetime(CURRENT_TIMESTAMP,'localtime') - datetime(birthday) > 34
```

标准 SQL：

```sql
SELECT player_name FROM Player WHERE CAST((JULIANDAY('now') - JULIANDAY(birthday)) AS REAL) / 365 >= 35
```

- 预测执行：成功，8731 行
- 标准执行：成功，8578 行

### question_id=1119

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：How many home team goal have been scored by Aaron Lennon?
- Evidence：Aaron Lennon refers to player_name = 'Aaron Lennon'

预测 SQL：

```sql
SELECT SUM(T1.home_team_goal) FROM Match AS T1 INNER JOIN Player AS T2 ON T1.home_player_1 = T2.player_api_id OR T1.home_player_2 = T2.player_api_id OR T1.home_player_3 = T2.player_api_id OR T1.home_player_4 = T2.player_api_id OR T1.home_player_5 = T2.player_api_id OR T1.home_player_6 = T2.player_api_id OR T1.home_player_7 = T2.player_api_id OR T1.home_player_8 = T2.player_api_id OR T1.home_player_9 = T2.player_api_id OR T1.home_player_10 = T2.player_api_id OR T1.home_player_11 = T2.player_api_id WHERE T2.player_name = 'Aaron Lennon'
```

标准 SQL：

```sql
SELECT SUM(t2.home_team_goal) FROM Player AS t1 INNER JOIN match AS t2 ON t1.player_api_id = t2.away_player_9 WHERE t1.player_name = 'Aaron Lennon'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1120

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Sum up the away team goal scored by both Daan Smith and Filipe Ferreira.
- Evidence：Daan Smith refers to player_name = 'Daan Smith'; Filipe Ferreira refers to player_name = 'Filipe Ferreira'

预测 SQL：

```sql
SELECT SUM(T1.away_team_goal) FROM Match AS T1 INNER JOIN Player AS T2 ON T1.away_player_1 = T2.player_api_id OR T1.away_player_2 = T2.player_api_id OR T1.away_player_3 = T2.player_api_id OR T1.away_player_4 = T2.player_api_id OR T1.away_player_5 = T2.player_api_id OR T1.away_player_6 = T2.player_api_id OR T1.away_player_7 = T2.player_api_id OR T1.away_player_8 = T2.player_api_id OR T1.away_player_9 = T2.player_api_id OR T1.away_player_10 = T2.player_api_id OR T1.away_player_11 = T2.player_api_id WHERE T2.player_name IN ('Daan Smith', 'Filipe Ferreira')
```

标准 SQL：

```sql
SELECT SUM(t2.away_team_goal) FROM Player AS t1 INNER JOIN match AS t2 ON t1.player_api_id = t2.away_player_5 WHERE t1.player_name IN ('Daan Smith', 'Filipe Ferreira')
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1121

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Calculate the total home team goal scored by players whose age are 30 years old and below.
- Evidence：age are 30 years old and below refers to SUBTRACT(datetime(CURRENT_TIMESTAMP,'localtime'), datetime(birthday) < 31)

预测 SQL：

```sql
SELECT SUM(home_team_goal) FROM Match WHERE home_player_1 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_2 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_3 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_4 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_5 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_6 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_7 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_8 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_9 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_10 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31) OR home_player_11 IN (SELECT player_api_id FROM Player WHERE strftime('%Y', datetime(CURRENT_TIMESTAMP,'localtime')) - strftime('%Y', datetime(birthday)) < 31)
```

标准 SQL：

```sql
SELECT SUM(t2.home_team_goal) FROM Player AS t1 INNER JOIN match AS t2 ON t1.player_api_id = t2.away_player_1 WHERE datetime(CURRENT_TIMESTAMP, 'localtime') - datetime(T1.birthday) < 31
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1126

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：State the name of players who came from Belgium.
- Evidence：name of players refers to player_name; Belgium is name of country

预测 SQL：

```sql
SELECT DISTINCT P.player_name FROM Player P JOIN Match M ON (P.player_api_id = M.home_player_1 OR P.player_api_id = M.home_player_2 OR P.player_api_id = M.home_player_3 OR P.player_api_id = M.home_player_4 OR P.player_api_id = M.home_player_5 OR P.player_api_id = M.home_player_6 OR P.player_api_id = M.home_player_7 OR P.player_api_id = M.home_player_8 OR P.player_api_id = M.home_player_9 OR P.player_api_id = M.home_player_10 OR P.player_api_id = M.home_player_11 OR P.player_api_id = M.away_player_1 OR P.player_api_id = M.away_player_2 OR P.player_api_id = M.away_player_3 OR P.player_api_id = M.away_player_4 OR P.player_api_id = M.away_player_5 OR P.player_api_id = M.away_player_6 OR P.player_api_id = M.away_player_7 OR P.player_api_id = M.away_player_8 OR P.player_api_id = M.away_player_9 OR P.player_api_id = M.away_player_10 OR P.player_api_id = M.away_player_11) JOIN Country C ON M.country_id = C.id WHERE C.name = 'Belgium'
```

标准 SQL：

```sql
SELECT t3.player_name FROM Country AS t1 INNER JOIN Match AS t2 ON t1.id = t2.country_id INNER JOIN Player AS t3 ON t2.home_player_1 = t3.player_api_id WHERE t1.name = 'Belgium'
```

- 预测执行：成功，1147 行
- 标准执行：成功，1514 行

### question_id=1127

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Locate players with vision scores of 90 and above, state the country of these players.
- Evidence：vision scores of 90 and above refers to vision > 89

预测 SQL：

```sql
SELECT DISTINCT P.player_name, C.name FROM Player_Attributes PA JOIN Player P ON PA.player_api_id = P.player_api_id JOIN Match M ON P.player_api_id IN (M.home_player_1, M.home_player_2, M.home_player_3, M.home_player_4, M.home_player_5, M.home_player_6, M.home_player_7, M.home_player_8, M.home_player_9, M.home_player_10, M.home_player_11, M.away_player_1, M.away_player_2, M.away_player_3, M.away_player_4, M.away_player_5, M.away_player_6, M.away_player_7, M.away_player_8, M.away_player_9, M.away_player_10, M.away_player_11) JOIN Country C ON M.country_id = C.id WHERE PA.vision > 89
```

标准 SQL：

```sql
SELECT DISTINCT t4.name FROM Player_Attributes AS t1 INNER JOIN Player AS t2 ON t1.player_api_id = t2.player_api_id INNER JOIN Match AS t3 ON t2.player_api_id = t3.home_player_8 INNER JOIN Country AS t4 ON t3.country_id = t4.id WHERE t1.vision > 89
```

- 预测执行：成功，38 行
- 标准执行：成功，5 行

### question_id=1131

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：What is the average heights of Italy players?
- Evidence：average heights refers to Avg(height); Italy is name of country

预测 SQL：

```sql
SELECT AVG(P.height) FROM Player P WHERE P.player_api_id IN (SELECT home_player_1 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_2 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_3 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_4 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_5 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_6 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_7 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_8 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_9 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_10 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT home_player_11 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_1 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_2 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_3 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_4 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_5 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_6 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_7 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_8 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_9 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_10 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy') UNION SELECT away_player_11 FROM Match WHERE country_id = (SELECT id FROM Country WHERE name = 'Italy'))
```

标准 SQL：

```sql
SELECT CAST(SUM(T1.height) AS REAL) / COUNT(T1.id) FROM Player AS T1 INNER JOIN Match AS T2 ON T1.id = T2.id INNER JOIN Country AS T3 ON T2.country_id = T3.ID WHERE T3.NAME = 'Italy'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1135

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Please provide top five football players' IDs who are among the lowest potential players and prefer to use the right foot when attacking.
- Evidence：lowest potential players refers to MIN(potential); prefer to use the right foot when attacking refers to preferred_foot = 'right'

预测 SQL：

```sql
SELECT player_api_id FROM Player_Attributes WHERE preferred_foot = 'right' GROUP BY player_api_id ORDER BY MIN(potential) ASC LIMIT 5
```

标准 SQL：

```sql
SELECT id FROM Player_Attributes WHERE preferred_foot = 'right' ORDER BY potential DESC LIMIT 5
```

- 预测执行：成功，5 行
- 标准执行：成功，5 行

### question_id=1136

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：How many players had the highest potential score for crossing that preferred to use their left foots while attacking?
- Evidence：highest potential score for crossing refers to MAX(crossing); preferred to use their left foots while attacking refers to preferred_foot = 'left'

预测 SQL：

```sql
SELECT COUNT(DISTINCT player_api_id) AS count FROM Player_Attributes WHERE preferred_foot = 'left' AND crossing = (SELECT MAX(crossing) FROM Player_Attributes WHERE preferred_foot = 'left')
```

标准 SQL：

```sql
SELECT COUNT(t1.id) FROM Player_Attributes AS t1 WHERE t1.preferred_foot = 'left' AND t1.crossing = ( SELECT MAX(crossing) FROM Player_Attributes)
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1141

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：Does the KSV Cercle Brugge team have a slow, balanced or fast speed class?
- Evidence：KSV Cercle Brugge refers to team_long_name = 'KSV Cercle Brugge'; speed class refers to buildUpPlaySpeedClass

预测 SQL：

```sql
SELECT ta.buildUpPlaySpeedClass FROM Team t JOIN Team_Attributes ta ON t.team_api_id = ta.team_api_id WHERE t.team_long_name = 'KSV Cercle Brugge' ORDER BY ta.date DESC LIMIT 1
```

标准 SQL：

```sql
SELECT DISTINCT t1.buildUpPlaySpeedClass FROM Team_Attributes AS t1 INNER JOIN Team AS t2 ON t1.team_api_id = t2.team_api_id WHERE t2.team_long_name = 'KSV Cercle Brugge'
```

- 预测执行：成功，1 行
- 标准执行：成功，2 行

### question_id=1144

- 数据库：`european_football_2`
- 难度：`simple`
- 问题：Please state the finishing rate and curve score of the player who has the heaviest weight.
- Evidence：finishing rate refer to finishing; curve score refer to curve; heaviest weight refers to MAX(weight)

预测 SQL：

```sql
SELECT T1.finishing, T1.curve FROM Player_Attributes AS T1 INNER JOIN Player AS T2 ON T1.player_api_id = T2.player_api_id ORDER BY T2.weight DESC LIMIT 1
```

标准 SQL：

```sql
SELECT id, finishing, curve FROM Player_Attributes WHERE player_api_id = ( SELECT player_api_id FROM Player ORDER BY weight DESC LIMIT 1 ) LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1148

- 数据库：`european_football_2`
- 难度：`moderate`
- 问题：What is the percentage of players that are under 180 cm who have an overall strength of more than 70?
- Evidence：percentage refers to DIVIDE(COUNT(height < 180 AND overall_rating > 70),COUNT(id)) * 100

预测 SQL：

```sql
SELECT 100.0 * SUM(T1.height < 180 AND T2.overall_rating > 70) / COUNT(T1.id) AS percentage FROM Player AS T1 INNER JOIN Player_Attributes AS T2 ON T1.player_api_id = T2.player_api_id
```

标准 SQL：

```sql
SELECT CAST(COUNT(CASE WHEN t2.overall_rating > 70 THEN t1.id ELSE NULL END) AS REAL) * 100 / COUNT(t1.id) percent FROM Player AS t1 INNER JOIN Player_Attributes AS t2 ON t1.player_api_id = t2.player_api_id WHERE t1.height < 180
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1149

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Are there more in-patient or outpatient who were male? What is the deviation in percentage?
- Evidence：male refers to SEX = 'M'; in-patient refers to Admission = '+'; outpatient refers to Admission = '-'; percentage = DIVIDE(COUNT(ID) where SEX = 'M' and Admission = '+', COUNT(ID) where SEX  = 'M' and Admission = '-')

预测 SQL：

```sql
SELECT CASE WHEN SUM(CASE WHEN Admission = '+' THEN 1 ELSE 0 END) > SUM(CASE WHEN Admission = '-' THEN 1 ELSE 0 END) THEN 'in-patient' ELSE 'outpatient' END AS answer, CAST(SUM(CASE WHEN Admission = '+' THEN 1 ELSE 0 END) AS REAL) / SUM(CASE WHEN Admission = '-' THEN 1 ELSE 0 END) AS percentage FROM Patient WHERE SEX = 'M'
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN Admission = '+' THEN 1 ELSE 0 END) AS REAL) * 100 / SUM(CASE WHEN Admission = '-' THEN 1 ELSE 0 END) FROM Patient WHERE SEX = 'M'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1166

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：What are the symptoms observed by the youngest patient to ever did a medical examination? Identify their diagnosis.
- Evidence：The larger the birthday value, the younger the person is, and vice versa; symptoms observed refers to the symptoms is not NULL

预测 SQL：

```sql
SELECT e.Symptoms, e.Diagnosis FROM Patient p JOIN Examination e ON p.ID = e.ID WHERE e.Symptoms IS NOT NULL ORDER BY p.Birthday DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.Symptoms, T1.Diagnosis FROM Patient AS T1 INNER JOIN Examination AS T2 ON T1.ID = T2.ID WHERE T2.Symptoms IS NOT NULL ORDER BY T1.Birthday DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1168

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：The oldest SJS patient's medical laboratory work was completed on what date, and what age was the patient when they initially arrived at the hospital?
- Evidence：The larger the birthday value, the younger the person is, and vice versa; 'SJS' refers to diagnosis; (SUBTRACT(year(`First Date`)), year(Birthday)); age of the patients when they initially arrived at the hospital refers to year(Birthday)

预测 SQL：

```sql
SELECT MAX(L.Date) AS lab_date, CAST(strftime('%Y', P."First Date") AS INTEGER) - CAST(strftime('%Y', P.Birthday) AS INTEGER) AS age_at_first_visit FROM Patient P JOIN Laboratory L ON P.ID = L.ID WHERE P.Diagnosis = 'SJS' AND P.Birthday = (SELECT MIN(Birthday) FROM Patient WHERE Diagnosis = 'SJS') GROUP BY P.ID
```

标准 SQL：

```sql
SELECT T1.Date, STRFTIME('%Y', T2.`First Date`) - STRFTIME('%Y', T2.Birthday),T2.Birthday FROM Laboratory AS T1 INNER JOIN Patient AS T2 ON T1.ID = T2.ID WHERE T2.Diagnosis = 'SJS' AND T2.Birthday IS NOT NULL ORDER BY T2.Birthday ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1170

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients hadn't undergone a medical examination until at least a year following their initial hospital visit?
- Evidence：hadn't undergone a medical examination until at least a year refers to SUBTRACT(year(`Examination Date`), year(`First Date`)) > = 1

预测 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Examination AS T1 INNER JOIN Patient AS T2 ON T1.ID = T2.ID WHERE CAST(strftime('%Y', T1."Examination Date") AS INTEGER) - CAST(strftime('%Y', T2."First Date") AS INTEGER) >= 1
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Examination AS T2 ON T1.ID = T2.ID WHERE T1.Admission = '+' AND STRFTIME('%Y', T2.`Examination Date`) - STRFTIME('%Y', T1.`First Date`) >= 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1175

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How old was the patient who had the highest hemoglobin count at the time of the examination, and what is the doctor's diagnosis?
- Evidence：How old the patient refers to SUBTRACT(year(`Examination Date`), year(Birthday)); the highest hemoglobin count refers to MAX(HGB)

预测 SQL：

```sql
SELECT CAST(strftime('%Y', E."Examination Date") AS INTEGER) - CAST(strftime('%Y', P.Birthday) AS INTEGER) AS Age, E.Diagnosis FROM Laboratory L JOIN Patient P ON L.ID = P.ID JOIN Examination E ON L.ID = E.ID ORDER BY L.HGB DESC LIMIT 1
```

标准 SQL：

```sql
SELECT STRFTIME('%Y', T2.Date) - STRFTIME('%Y', T1.Birthday), T1.Diagnosis FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID ORDER BY T2.HGB DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1177

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：Was the total cholesterol status for the patient id 2927464 on 1995-9-4 at the normal level?
- Evidence：total cholesterol normal level refers to N < 250

预测 SQL：

```sql
SELECT CASE WHEN "T-CHO" < 250 THEN 'yes' ELSE 'no' END FROM Laboratory WHERE ID = 2927464 AND Date = '1995-09-04'
```

标准 SQL：

```sql
SELECT CASE WHEN `T-CHO` < 250 THEN 'Normal' ELSE 'Abnormal' END FROM Laboratory WHERE ID = 2927464 AND Date = '1995-09-04'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1179

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For the patient who was diagnosed with SLE on 1994/2/19, what was his/her anti-Cardiolipin antibody concentration status on 1993/11/12?
- Evidence：diagnosed with SLE refers to Diagnosis = 'SLE'; 1994/2/19 refers to Description = '1994-02-19'; anti-Cardiolipin refers to aCL IgM; 1993/11/12 refers to Examination Date = '1993/11/12'

预测 SQL：

```sql
SELECT e."aCL IgM" FROM Examination e WHERE e."Examination Date" = '1993-11-12' AND e.ID IN (SELECT ID FROM Patient WHERE Description = '1994-02-19' AND Diagnosis = 'SLE')
```

标准 SQL：

```sql
SELECT `aCL IgA`, `aCL IgG`, `aCL IgM` FROM Examination WHERE ID IN ( SELECT ID FROM Patient WHERE Diagnosis = 'SLE' AND Description = '1994-02-19' ) AND `Examination Date` = '1993-11-12'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1185

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：For the patient who was born on 1959/2/18, what is the decrease rate for his/her total cholesterol from November to December in 1981?
- Evidence：born on 1959/2/18 refers to Birthday = '1959-02-18'; calculation = SUBTRACT(SUM(Birthday = '1959-02-18' and Date like '1981-11-%' THEN `T-CHO`), SUM(Birthday = '1959-02-18' and Date like '1981-12-%' THEN `T-CHO`))

预测 SQL：

```sql
SELECT SUM(CASE WHEN L.Date LIKE '1981-11-%' THEN L."T-CHO" ELSE 0 END) - SUM(CASE WHEN L.Date LIKE '1981-12-%' THEN L."T-CHO" ELSE 0 END) AS decrease_rate FROM Laboratory L JOIN Patient P ON L.ID = P.ID WHERE P.Birthday = '1959-02-18' AND (L.Date LIKE '1981-11-%' OR L.Date LIKE '1981-12-%')
```

标准 SQL：

```sql
SELECT CAST((SUM(CASE WHEN T2.Date LIKE '1981-11-%' THEN T2.`T-CHO` ELSE 0 END) - SUM(CASE WHEN T2.Date LIKE '1981-12-%' THEN T2.`T-CHO` ELSE 0 END)) AS REAL) / SUM(CASE WHEN T2.Date LIKE '1981-12-%' THEN T2.`T-CHO` ELSE 0 END) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.Birthday = '1959-02-18'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1186

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Lists all patients by ID who were diagnosed with Behcet's and had their exams between 01/01/197 and 12/31/1997.
- Evidence：'Behcet' refers to diagnosis; exam between 01/01/1997 and 12/31/1997 refers to YEAR(Description) > = '1997-1-1' AND YEAR(Description) < '1998-1-1'

预测 SQL：

```sql
SELECT ID FROM Patient WHERE Diagnosis LIKE '%Behcet%' AND Description >= '1997-01-01' AND Description < '1998-01-01'
```

标准 SQL：

```sql
SELECT ID FROM Examination WHERE `Examination Date` BETWEEN '1997-01-01' AND '1997-12-31' AND Diagnosis = 'Behcet'
```

- 预测执行：成功，32 行
- 标准执行：成功，5 行

### question_id=1190

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：What percentage of patients with a proteinuria level within the normal range have a uric acid level below the normal range?
- Evidence：proteinuria level within the normal range refers to `U-PRO` > 0 AND `U-PRO` < 30; uric acid level below the normal range refers to UA < = 6.5; calculation = MULTIPLY(DIVIDE(UA < = 6.5, `U-PRO` > 0 AND `U-PRO` < 30)，100)

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN UA <= 6.5 THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) AS percentage FROM Laboratory WHERE CAST("U-PRO" AS REAL) > 0 AND CAST("U-PRO" AS REAL) < 30
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN UA <= 6.5 THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(ID) FROM Laboratory WHERE `U-PRO` > 0 AND `U-PRO` < 30
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1197

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：When was the medical information on patient number 48473 first documented, and what disease did she have?
- Evidence：medical information first documented refers to Description; disease refers to diagnosis; patient number refers to id

预测 SQL：

```sql
SELECT Description, Diagnosis FROM Patient WHERE ID = 48473
```

标准 SQL：

```sql
SELECT `First Date`, Diagnosis FROM Patient WHERE ID = 48473
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1199

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How many patients who underwent testing in 1997 had protein levels outside the normal range?
- Evidence：underwent testing in 1997 refers to YEAR(DATE) = '1997'; protein levels within the normal range refers to tp > 6 and tp < 8.5

预测 SQL：

```sql
SELECT COUNT(DISTINCT ID) FROM Laboratory WHERE strftime('%Y', Date) = '1997' AND (TP <= 6 OR TP >= 8.5)
```

标准 SQL：

```sql
SELECT COUNT(ID) FROM Laboratory WHERE (ALB <= 6.0 OR ALB >= 8.5) AND STRFTIME('%Y', Date) = '1997'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1200

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：What proportion of patients who had signs of thrombocytopenia had SLE diagnosed?
- Evidence：thrombocytopenia' refers to symptoms; 'SLE' refers to diagnosis; calculation =  DIVIDE(SUM(DIAGNOSIS LIKE '%ITP%'), SUM(DIAGNOSIS LIKE '%SLE%')) MULTIPLY 100

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN Diagnosis LIKE '%ITP%' THEN 1 ELSE 0 END) AS REAL) * 100.0 / SUM(CASE WHEN Diagnosis LIKE '%SLE%' THEN 1 ELSE 0 END) FROM Patient
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN Diagnosis = 'SLE' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(ID) FROM Examination WHERE Symptoms = 'thrombocytopenia'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1203

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How many patients who were female got white blood cells that were below 3.5?
- Evidence：female refers to SEX = 'F'; white blood cells that were below 3.5 refers to WBC < 3.5

预测 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.SEX = 'F' AND T2.WBC < 3.5
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.WBC < 3.5 AND T1.SEX = 'F'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1204

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How long did it take after patient number 821298 arrived at the hospital for the first time before her evaluation began?
- Evidence：DATEDIFF(`Examination Date`, `First Date`)

预测 SQL：

```sql
SELECT CAST(julianday(e.`Examination Date`) - julianday(p.`First Date`) AS INTEGER) AS datediff FROM Patient p JOIN Examination e ON p.ID = e.ID WHERE p.ID = 821298
```

标准 SQL：

```sql
SELECT STRFTIME('%d', T3.`Examination Date`) - STRFTIME('%d', T1.`First Date`) FROM Patient AS T1 INNER JOIN Examination AS T3 ON T1.ID = T3.ID WHERE T1.ID = 821298
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1205

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Was the patient with the number 57266's uric acid within a normal range?
- Evidence：uric acid within a normal range refers to UA > 8.0 and SEX = 'M'OR UA > 6.5 and SEX = 'F'

预测 SQL：

```sql
SELECT CASE WHEN COUNT(CASE WHEN p.SEX = 'M' AND l.UA > 8.0 THEN 1 WHEN p.SEX = 'F' AND l.UA > 6.5 THEN 1 END) > 0 THEN 'yes' ELSE 'no' END as within_normal_range FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE p.ID = 57266
```

标准 SQL：

```sql
SELECT CASE WHEN (T1.SEX = 'F' AND T2.UA > 6.5) OR (T1.SEX = 'M' AND T2.UA > 8.0) THEN true ELSE false END FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.ID = 57266
```

- 预测执行：成功，1 行
- 标准执行：成功，67 行

### question_id=1207

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：List all patients with their sex and date of birthday, whose AST glutamic oxaloacetic transaminase (GOT) index is within normal range for loboratory examination in 1994.
- Evidence：AST glutamic oxaloacetic transaminase (GOT) index is within normal range refers to GOT < 60; examination in 1994 refers to year(Date) = 1994

预测 SQL：

```sql
SELECT DISTINCT P.ID, P.SEX, P.Birthday FROM Patient P INNER JOIN Laboratory L ON P.ID = L.ID WHERE L.GOT < 60 AND strftime('%Y', L.Date) = '1994'
```

标准 SQL：

```sql
SELECT DISTINCT T1.SEX, T1.Birthday FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.GOT < 60 AND STRFTIME('%Y', T2.Date) = '1994'
```

- 预测执行：成功，97 行
- 标准执行：成功，97 行

### question_id=1211

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Provide the ID and age of patient with lactate dehydrogenase (LDH) between 100-300 index above the normal range.
- Evidence：age refers to SUBTRACT(year(current_timestamp), year(Birthday)); lactate dehydrogenase (LDH) between 100-300 index above the normal range refers to LDH between 600 and 800;

预测 SQL：

```sql
SELECT DISTINCT p.ID, CAST(strftime('%Y', 'now') AS INTEGER) - CAST(strftime('%Y', p.Birthday) AS INTEGER) AS age FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE l.LDH BETWEEN 600 AND 800
```

标准 SQL：

```sql
SELECT DISTINCT T1.ID, STRFTIME('%Y', CURRENT_TIMESTAMP) - STRFTIME('%Y', T1.Birthday) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.LDH > 600 AND T2.LDH < 800
```

- 预测执行：成功，68 行
- 标准执行：成功，65 行

### question_id=1213

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Name the ID of the patient who is born on the April 1st, 1982. Is his/her alkaliphophatase (ALP) within normal range?
- Evidence：alkaliphophatase (ALP) within normal range refers to ALP < 300

预测 SQL：

```sql
SELECT p.ID, l.ALP FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE p.Birthday = '1982-04-01'
```

标准 SQL：

```sql
SELECT T1.ID , CASE WHEN T2.ALP < 300 THEN 'normal' ELSE 'abNormal' END FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.Birthday = '1982-04-01'
```

- 预测执行：成功，35 行
- 标准执行：成功，35 行

### question_id=1217

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For all patient born in 1982, state if their albumin is within normal range.
- Evidence：Year(Birthday) = '1982'; albumin is within normal range refers to ALB between 3.5 and 5.5

预测 SQL：

```sql
SELECT P.ID, L.ALB, CASE WHEN L.ALB BETWEEN 3.5 AND 5.5 THEN 'Yes' ELSE 'No' END AS within_normal_range FROM Patient P JOIN Laboratory L ON P.ID = L.ID WHERE strftime('%Y', P.Birthday) = '1982'
```

标准 SQL：

```sql
SELECT CASE WHEN T2.ALB >= 3.5 AND T2.ALB <= 5.5 THEN 'normal' ELSE 'abnormal' END FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE STRFTIME('%Y', T1.Birthday) = '1982'
```

- 预测执行：成功，35 行
- 标准执行：成功，35 行

### question_id=1219

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For all patients with normal uric acid (UA), what is the average UA index based on their latest laboratory examination result?
- Evidence：uric acid (UA) with normal range refers to UA < 8.0 and SEX = 'M' or UA < 6.5 and SEX = 'F'; average UA index refers to AVG(UA)

预测 SQL：

```sql
WITH latest_lab AS ( SELECT L.ID, L.Date, L.UA, P.SEX FROM Laboratory L JOIN Patient P ON L.ID = P.ID WHERE (L.ID, L.Date) IN ( SELECT ID, MAX(Date) FROM Laboratory GROUP BY ID ) ) SELECT AVG(UA) FROM latest_lab WHERE (SEX = 'M' AND UA < 8.0) OR (SEX = 'F' AND UA < 6.5)
```

标准 SQL：

```sql
SELECT AVG(T2.UA) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE (T2.UA < 6.5 AND T1.SEX = 'F') OR (T2.UA < 8.0 AND T1.SEX = 'M') AND T2.Date = ( SELECT MAX(Date) FROM Laboratory )
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1222

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How many male patients are are with creatinine index out of the normal range?
- Evidence：creatinine (CRE) out of the normal range refers to CRE > = 1.5; Male refers to Sex = 'M'

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Patient.SEX = 'M' AND Laboratory.CRE >= 1.5
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.CRE >= 1.5 AND T1.SEX = 'M'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1225

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：List and group all patients by sex for total bilirubin (T-BIL) level not within the normal range.
- Evidence：List refers to GROUP_CONCAT(DISTINCT ID); total bilirubin (T-BIL) not within normal range refers to T-BIL > = 2.0

预测 SQL：

```sql
SELECT Patient.SEX, GROUP_CONCAT(DISTINCT Patient.ID) AS "GROUP_CONCAT(DISTINCT ID)" FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Laboratory."T-BIL" >= 2.0 GROUP BY Patient.SEX
```

标准 SQL：

```sql
SELECT T1.ID,T1.SEX FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.`T-BIL` >= 2.0 GROUP BY T1.SEX,T1.ID
```

- 预测执行：成功，2 行
- 标准执行：成功，10 行

### question_id=1227

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：What is the average age of the male patient with high cholesterol?
- Evidence：average age = DIVIDE(SUM(SUBTRACT(YEAR(NOW()), YEAR(birthday))), COUNT(ID)); male patient refers to sex = 'M'; high cholesterol refers to `T-CHO` > = 250;

预测 SQL：

```sql
SELECT AVG(CAST(strftime('%Y', 'now') AS INTEGER) - CAST(strftime('%Y', p.Birthday) AS INTEGER)) AS average_age FROM Patient p WHERE p.SEX = 'M' AND p.ID IN (SELECT DISTINCT l.ID FROM Laboratory l WHERE l."T-CHO" >= 250)
```

标准 SQL：

```sql
SELECT AVG(STRFTIME('%Y', date('NOW')) - STRFTIME('%Y', T1.Birthday)) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.`T-CHO` >= 250 AND T1.SEX = 'M'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1233

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：List each patient's ID and blood glucose (GLU) index that were within normal range for patient's whose data was first recorded in 1991.
- Evidence：blood glucose (GLU) index that were within normal range refers to GLU < 180; data that was first recorded in 1991 refers to year(Description) = 1991;

预测 SQL：

```sql
SELECT Patient.ID, Laboratory.GLU FROM Patient INNER JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE strftime('%Y', Patient.Description) = '1991' AND Laboratory.GLU < 180
```

标准 SQL：

```sql
SELECT DISTINCT T1.ID, T2.GLU FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE STRFTIME('%Y', T1.`First Date`) = '1991' AND T2.GLU < 180
```

- 预测执行：成功，82 行
- 标准执行：成功，74 行

### question_id=1239

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：Name the ID and age of patient with two or more laboratory examinations which show their hematoclit level exceeded the normal range.
- Evidence：age = SUBTRACT(year(current_timestamp), year(Birthday)); patient with two or more laboratory examinations refers to COUNT(ID) > 2; hematoclit level exceeded the normal range refers to HCT > = 52;

预测 SQL：

```sql
SELECT P.ID, CAST(strftime('%Y', 'now') AS INTEGER) - CAST(strftime('%Y', P.Birthday) AS INTEGER) AS age FROM Patient P INNER JOIN Laboratory L ON P.ID = L.ID WHERE L.HCT >= 52 GROUP BY P.ID HAVING COUNT(L.ID) > 2
```

标准 SQL：

```sql
SELECT DISTINCT T1.ID, STRFTIME('%Y', CURRENT_TIMESTAMP) - STRFTIME('%Y', T1.Birthday) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.ID IN ( SELECT ID FROM Laboratory WHERE HCT >= 52 GROUP BY ID HAVING COUNT(ID) >= 2 )
```

- 预测执行：成功，2 行
- 标准执行：成功，3 行

### question_id=1241

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：For patients with abnormal platelet level, state the number of patients with lower than normal range. How is it compare to the number of patients with higher than normal range?
- Evidence：abnormal platelet level refers to PLT <= 100 or PLT >= 400; platelet level lower than normal range refers to PLT < 100; calculation = SUBTRACT(SUM(PLT < 100), SUM(PLT > 400)); platelet level higher than normal range refers to PLT > 400;

预测 SQL：

```sql
SELECT SUM(CASE WHEN PLT < 100 THEN 1 ELSE 0 END) as lower_count, SUM(CASE WHEN PLT < 100 THEN 1 ELSE 0 END) - SUM(CASE WHEN PLT > 400 THEN 1 ELSE 0 END) as difference FROM Laboratory WHERE PLT <= 100 OR PLT >= 400
```

标准 SQL：

```sql
SELECT SUM(CASE WHEN T2.PLT <= 100 THEN 1 ELSE 0 END) - SUM(CASE WHEN T2.PLT >= 400 THEN 1 ELSE 0 END) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1242

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：For laboratory examinations take in 1984, list all patients below 50 years old with normal platelet level.
- Evidence：laboratory examinations take in 1984 refers to YEAR(Date) = '1984'; below 50 years old = SUBTRACT(year(current_timestamp), year(Birthday)) < 50; normal platelet level refers to PLT between 100 and 400; 

预测 SQL：

```sql
SELECT DISTINCT T1.ID FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE strftime('%Y', T2.Date) = '1984' AND CAST(strftime('%Y', 'now') AS INTEGER) - CAST(strftime('%Y', T1.Birthday) AS INTEGER) < 50 AND T2.PLT BETWEEN 100 AND 400
```

标准 SQL：

```sql
SELECT DISTINCT T1.ID FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.PLT BETWEEN 100 AND 400 AND STRFTIME('%Y', T2.Date) - STRFTIME('%Y', T1.Birthday) < 50 AND STRFTIME('%Y', T2.Date) = '1984'
```

- 预测执行：成功，5 行
- 标准执行：成功，76 行

### question_id=1243

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：For all patients who are older than 55 years old, what is the percentage of female who has abnormal prothrombin time (PT)?
- Evidence：older than 55 years old = SUBTRACT(year(current_timestamp), year(Birthday)) > 55; abnormal prothrombin time (PT) refers to PT > = 14; percentage = DIVIDE(SUM(PT > = 14 AND SEX = 'F'), SUM(PT > = 14)) * 100; female refers to sex = 'F'; 

预测 SQL：

```sql
SELECT CAST(SUM(L.PT >= 14 AND P.SEX = 'F') AS REAL) * 100.0 / SUM(L.PT >= 14) FROM Patient P JOIN Laboratory L ON P.ID = L.ID WHERE (CAST(STRFTIME('%Y', 'now') AS INTEGER) - CAST(STRFTIME('%Y', P.Birthday) AS INTEGER)) > 55
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.PT >= 14 AND T1.SEX = 'F' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(*) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE STRFTIME('%Y', CURRENT_TIMESTAMP) - STRFTIME('%Y', T1.Birthday) > 55
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1245

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For the examinations done after 1997/1/1, how many of them have the result of an inactivated partial prothrom bin time?
- Evidence：examinations done after 1997/1/1 refers to `Examination Date` > '1997-01-01'; normal activated partial prothrom bin time refesr to APTT < 45;

预测 SQL：

```sql
SELECT COUNT(*) AS count FROM Examination e WHERE e."Examination Date" > '1997-01-01' AND e.ID IN (SELECT l.ID FROM Laboratory l WHERE l.APTT >= 45)
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.Date > '1997-01-01' AND T2.APTT >= 45
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1247

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：Among the male patients who have a normal level of white blood cells, how many of them have an abnormal fibrinogen level?
- Evidence：male patients refers to Sex = 'M'; normal level of white blood cells refers to WBC > 3.5 and WBC <9.0; abnormal fibrinogen level refers to FG < = 150 or FG > = 450; Don't compute repetitive ones.

预测 SQL：

```sql
SELECT COUNT(DISTINCT P.ID) FROM Patient P JOIN Laboratory L ON P.ID = L.ID WHERE P.SEX = 'M' AND L.WBC > 3.5 AND L.WBC < 9.0 AND (L.FG <= 150 OR L.FG >= 450)
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.FG <= 150 OR T2.FG >= 450 AND T2.WBC > 3.5 AND T2.WBC < 9.0 AND T1.SEX = 'M'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1248

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients born after 1980/1/1 have an abnormal fibrinogen level?
- Evidence：born after 1980/1/1 refers to Birthday > '1980-01-01'; normal fibrinogen level refers to FG between 150 and 450; Should return the number of distinct patients.

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Patient.Birthday > '1980-01-01' AND (Laboratory.FG < 150 OR Laboratory.FG > 450)
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.FG <= 150 OR T2.FG >= 450 AND T1.Birthday > '1980-01-01'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1249

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：Please list the disease names of the patients that have a proteinuria level higher than normal.
- Evidence：disease names refers to Diagnosis; proteinuria level higher than normal refers to `U-PRO` > = 30;

预测 SQL：

```sql
SELECT DISTINCT T1.Diagnosis FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE CAST(T2."U-PRO" AS REAL) >= 30
```

标准 SQL：

```sql
SELECT T1.Diagnosis FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.`U-PRO` >= 30
```

- 预测执行：成功，37 行
- 标准执行：成功，1359 行

### question_id=1250

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Which patient has a normal proteinuria level and is diagnosed with SLE? Please give his or her patient ID.
- Evidence：normal proteinuria level refers to 0 < `U-PRO` < 30; diagnosed with SLE refers to Diagnosis = 'SLE';

预测 SQL：

```sql
SELECT DISTINCT p.ID FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE p.Diagnosis = 'SLE' AND CAST(l."U-PRO" AS REAL) > 0 AND CAST(l."U-PRO" AS REAL) < 30
```

标准 SQL：

```sql
SELECT DISTINCT T1.ID FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.`U-PRO` > 0 AND T2.`U-PRO` < 30 AND T1.Diagnosis = 'SLE'
```

- 预测执行：成功，19 行
- 标准执行：成功，24 行

### question_id=1251

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How many patients with an Ig G higher than normal?
- Evidence：Ig G higher than normal refers to IGG >= 2000; Should consider DISTINCT in the final result;

预测 SQL：

```sql
SELECT COUNT(DISTINCT ID) FROM Laboratory WHERE IGG >= 2000
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID INNER JOIN Examination AS T3 ON T3.ID = T2.ID WHERE T2.IGG >= 2000
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1252

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients with a normal Ig G level, how many of them have symptoms?
- Evidence：normal Ig G level refers to IGG > 900 and IGG < 2000; have symptoms refers to Symptoms IS NOT NULL;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Laboratory.ID) FROM Laboratory INNER JOIN Examination ON Laboratory.ID = Examination.ID WHERE Laboratory.IGG > 900 AND Laboratory.IGG < 2000 AND Examination.Symptoms IS NOT NULL
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID INNER JOIN Examination AS T3 ON T3.ID = T2.ID WHERE T2.IGG BETWEEN 900 AND 2000 AND T3.Symptoms IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1254

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients with a normal Ig A level came to the hospital after 1990/1/1?
- Evidence：normal Ig A level refers to IGA > 80 AND IGA < 500; came to the hospital after 1990/1/1 refers to YEAR(`First Date`) > = 1990;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient INNER JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Laboratory.IGA > 80 AND Laboratory.IGA < 500 AND strftime('%Y', Patient."First Date") >= '1990'
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.IGA BETWEEN 80 AND 500 AND  strftime('%Y',  T1.`First Date`) > '1990'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1256

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients with a abnormal C-reactive protein don't have their data recorded?
- Evidence：abnormal C-reactive protein refers to CRP ='+'; don't have data recorded refers to Description IS NULL;

预测 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Laboratory AS T1 INNER JOIN Patient AS T2 ON T1.ID = T2.ID WHERE T1.CRP = '+' AND T2.Description IS NULL
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE (T2.CRP = '+' ) AND T1.Description IS NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1260

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：Please list the ID of the patient whose RF is normal and who is older than 60.
- Evidence：RF is normal refers to RF < 20; older than 60 = SUBTRACT((YEAR(CURDATE()), YEAR(Birthday))) > 60;

预测 SQL：

```sql
SELECT DISTINCT p.ID FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE CAST(REPLACE(l.RF, '<', '') AS REAL) < 20 AND (strftime('%Y', 'now') - strftime('%Y', p.Birthday)) > 60
```

标准 SQL：

```sql
SELECT T1.ID FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.RF < 20 AND STRFTIME('%Y', DATE('now')) - STRFTIME('%Y', T1.Birthday) > 60
```

- 预测执行：成功，76 行
- 标准执行：成功，280 行

### question_id=1261

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How many patients with a normal RF don't have thrombosis?
- Evidence：normal RF refers to RF < 20; don't have thrombosis refers to Thrombosis = '0';

预测 SQL：

```sql
SELECT COUNT(DISTINCT L.ID) FROM Laboratory L JOIN Examination E ON L.ID = E.ID WHERE CAST(REPLACE(L.RF, '<', '') AS REAL) < 20 AND E.Thrombosis = 0
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Examination AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.RF < 20 AND T1.Thrombosis = 0
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1264

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients have blood clots in veins, how many of them have a normal level of complement 4?
- Evidence：APS will result in Blood Clots in veins; normal level of complement 4 refers to C4 > 10; Should compute the number of different ones

预测 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.Diagnosis LIKE '%APS%' AND T2.C4 > 10
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.C4 > 10 AND T1.Diagnosis = 'APS'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1265

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients have a normal level of anti-ribonuclear protein and have been admitted to the hospital?
- Evidence：normal level of anti-ribonuclear protein refers to RNP = '-', '+-'; And'-' means 'negative'; '+-' refers to '0'; admitted to the hospital refers to Admission = '+'; Should consider DISTINCT in the final result;

预测 SQL：

```sql
SELECT COUNT(DISTINCT p.ID) FROM Patient p INNER JOIN Laboratory l ON p.ID = l.ID WHERE l.RNP IN ('negative', '0') AND p.Admission = '+'
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.RNP = 'negative' OR T2.RNP = '0' AND T1.Admission = '+'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1267

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients with normal anti-SM, how many of them does not have thrombosis?
- Evidence：normal anti-SM refers to SM IN('-', '+-'); SM = 'negative' means '-'; SM = '0' means '+-'; SM = '1' means '+'; does not have thrombosis refers to Thrombosis = 0;

预测 SQL：

```sql
SELECT COUNT(DISTINCT l.ID) as count FROM Laboratory l JOIN Examination e ON l.ID = e.ID WHERE l.SM IN ('negative', '0') AND e.Thrombosis = 0
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Examination AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.SM IN ('negative','0') AND T1.Thrombosis = 0
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1268

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：For the patients with an abnormal anti-SM, please list the IDs of the three youngest ones.
- Evidence：abnormal anti-SM refers to SM NOT IN ('negative', '0'); youngest refers to MAX(Birthday);

预测 SQL：

```sql
SELECT p.ID FROM Patient p WHERE p.ID IN (SELECT DISTINCT l.ID FROM Laboratory l WHERE l.SM NOT IN ('negative', '0')) ORDER BY p.Birthday DESC LIMIT 3
```

标准 SQL：

```sql
SELECT T1.ID FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.SM NOT IN ('negative','0') ORDER BY T1.Birthday DESC LIMIT 3
```

- 预测执行：成功，3 行
- 标准执行：成功，3 行

### question_id=1269

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Please list the IDs of the patients who had the examination done after 1997/1/1 and had a normal anti-scl70.
- Evidence：examination done after 1997/1/1 refers to `Examination Date` >  1997-01-01; normal anti-scl70 refers to SC170 IN('negative','0');

预测 SQL：

```sql
SELECT DISTINCT e.ID FROM Examination e JOIN Laboratory l ON e.ID = l.ID WHERE e."Examination Date" > '1997-01-01' AND l.SC170 IN ('negative','0')
```

标准 SQL：

```sql
SELECT T1.ID FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.SC170 IN ('negative','0') AND T2.Date > 1997-01-01
```

- 预测执行：成功，0 行
- 标准执行：成功，24 行

### question_id=1271

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients with a normal anti-SSA came to the hospital before 2000?
- Evidence：normal anti-SSA refers to SSA IN('-','+-'); came to the hospital before 2000 refers to YEAR(`First Date`) < 2000; Should compute the number of distinct ones

预测 SQL：

```sql
SELECT COUNT(DISTINCT p.ID) FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE l.SSA IN ('-', '+-') AND CAST(SUBSTR(p."First Date", 1, 4) AS INTEGER) < 2000
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.SSA IN ('negative', '0') AND STRFTIME('%Y', T2.Date) < '2000'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1273

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients have a normal anti-SSB and are diagnosed with SLE in the examination?
- Evidence：normal anti-SSB refers to SSB IN('-', '+-'); '-' is expressed as 'negative' and '+-' is expressed as '0' in the database ; diagnosed with SLE refers to Diagnosis = 'SLE'; Should compute the number of distinct ones

预测 SQL：

```sql
SELECT COUNT(DISTINCT p.ID) FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE p.Diagnosis = 'SLE' AND l.SSB IN ('negative', '0')
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.SSB = 'negative' OR '0' AND T1.Diagnosis = 'SLE'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1274

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For the patients whose anti-SSB are normal, how many of them have other symptoms observed in their examination?
- Evidence：anti-SSB are normal refers to SSB IN ('negative', '0'); have other symptoms refers to Symptoms IS NOT NULL; Should compute the number of distinct ones

预测 SQL：

```sql
SELECT COUNT(DISTINCT e.ID) FROM Examination e WHERE e.ID IN (SELECT ID FROM Laboratory WHERE SSB IN ('negative', '0')) AND e.Symptoms IS NOT NULL
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Examination AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.SSB = 'negative' OR '0' AND T1.Symptoms IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1275

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients who has a normal level of anti-centromere and a normal level of anti-SSB, how many of them are male?
- Evidence：normal level of anti-centromere refers to CENTROMEA IN('-', '+-'); normal level of anti-SSB refers to SSB IN('-', '+-'); male refers to Sex = 'M'; Should consider DISTINCT in the final result;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Laboratory.CENTROMEA IN ('-', '+-') AND Laboratory.SSB IN ('-', '+-') AND Patient.SEX = 'M'
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.CENTROMEA IN ('negative', '0') AND T2.SSB IN ('negative', '0') AND T1.SEX = 'M'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1276

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：For the patients who have an abnormal level of anti-DNA, please list the diseases they are diagnosed with.
- Evidence：abnormal level of anti-DNA refers to DNA > = 8; diseases refers to Diagnosis;

预测 SQL：

```sql
SELECT DISTINCT p.Diagnosis FROM Laboratory l JOIN Patient p ON l.ID = p.ID WHERE CAST(l.DNA AS REAL) >= 8
```

标准 SQL：

```sql
SELECT DISTINCT(T1.Diagnosis) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.DNA >= 8
```

- 预测执行：成功，8 行
- 标准执行：成功，3 行

### question_id=1277

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients have a normal anti-DNA level, yet their data are not recorded.
- Evidence：normal anti-DNA level refers to DNA < 8; data are not recorded refers to Description IS NULL; Should compute the number of unique ones

预测 SQL：

```sql
SELECT COUNT(DISTINCT Laboratory.ID) as count FROM Laboratory JOIN Patient ON Laboratory.ID = Patient.ID WHERE CAST(Laboratory.DNA AS REAL) < 8 AND Patient.Description IS NULL
```

标准 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.DNA < 8 AND T1.Description IS NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1278

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：Of the patients with an normal level of IGG, how many of them admitted to the hospital?
- Evidence：normal level of IGG refers to 900 < IGG < 2000; admitted to the hospital refers to Admission = '+';

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) as patient_count FROM Laboratory JOIN Patient ON Laboratory.ID = Patient.ID WHERE Laboratory.IGG > 900 AND Laboratory.IGG < 2000 AND Patient.Admission = '+'
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.IGG > 900 AND T2.IGG <2000 AND  T1.Admission = '+'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1279

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：What is the percentage of patient who has a abnormal level of glutamic oxaloacetic transaminase level, yet he or she is diagnosed with SLE?
- Evidence：abnormal level of glutamic oxaloacetic transaminase refers to GOT > = 60; percentage = MULTIPLY(DIVIDE(COUNT(ID WHERE GOT > = 60 AND Diagnosis = 'SLE'), COUNT(ID WHERE GOT > = 60)), 1.0);

预测 SQL：

```sql
SELECT CAST(COUNT(DISTINCT CASE WHEN p.Diagnosis = 'SLE' THEN l.ID END) AS REAL) * 1.0 / COUNT(DISTINCT l.ID) AS percentage FROM Laboratory l JOIN Patient p ON l.ID = p.ID WHERE l.GOT >= 60
```

标准 SQL：

```sql
SELECT COUNT(CASE WHEN T1.Diagnosis LIKE '%SLE%' THEN T1.ID ELSE 0 END) / COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.`GOT` >= 60
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1280

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How many male patients have their glutamic oxaloacetic transaminase in the normal range?
- Evidence：male refers to Sex = 'M'; glutamic oxaloacetic transaminase in the normal range refers to GOT < 60;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Patient.SEX = 'M' AND Laboratory.GOT < 60
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.GOT < 60 AND T1.SEX = 'M'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1283

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：For the patients with the normal glutamic pylvic transaminase level, how many of them are male?
- Evidence：normal glutamic pylvic transaminase level refers to GOT < 60; male refers to Sex = 'M';

预测 SQL：

```sql
SELECT COUNT(DISTINCT T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.GOT < 60 AND T1.SEX = 'M'
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.GOT < 60 AND T1.SEX = 'M'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1284

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For the patient with the highest lactate dehydrogenase in the normal range, when was his or her data first recorded?
- Evidence：highest lactate dehydrogenase in the normal range refers to MAX(LDH < 500); when the data first recorded refers to MIN(First Date);

预测 SQL：

```sql
SELECT MIN(T1.`First Date`) AS `MIN(First Date)` FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.LDH = (SELECT MAX(LDH) FROM Laboratory WHERE LDH < 500)
```

标准 SQL：

```sql
SELECT T1.`First Date` FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.LDH < 500 ORDER BY T2.LDH ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1285

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：When is the latest patient's medical data recorded? This patient should have an abnormal level of lactate dehydrogenase.
- Evidence：latest patient refers to ID with MAX('First Date'); abnormal level of lactate dehydrogenase refers to LDH > = 500;

预测 SQL：

```sql
SELECT L.Date FROM Laboratory L JOIN Patient P ON L.ID = P.ID WHERE L.LDH >= 500 AND P."First Date" = ( SELECT MAX(P2."First Date") FROM Patient P2 JOIN Laboratory L2 ON P2.ID = L2.ID WHERE L2.LDH >= 500 )
```

标准 SQL：

```sql
SELECT T1.`First Date` FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.LDH >= 500 ORDER BY T1.`First Date` DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1286

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：For the patient with an abnormal alkaliphophatase level, how many of them are admitted to the hospital?
- Evidence：abnormal alkaliphophatase level refers to ALP > = 300; admitted to the hospital refers to Admission = '+';

预测 SQL：

```sql
SELECT COUNT(DISTINCT L.ID) FROM Laboratory L INNER JOIN Patient P ON L.ID = P.ID WHERE L.ALP >= 300 AND P.Admission = '+'
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.ALP >= 300 AND T1.Admission = '+'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1287

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients followed at the outpatient clinic, how many of them have a normal level of alkaliphophatase?
- Evidence：followed at the outpatient clinic refers to Admission = '-'; normal level of alkaliphophatase refers to ALP < 300;

预测 SQL：

```sql
SELECT COUNT(DISTINCT p.ID) FROM Patient p JOIN Laboratory l ON p.ID = l.ID WHERE p.Admission = '-' AND l.ALP < 300
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.ALP < 300 AND T1.Admission = '-'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1289

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For the patients who are diagnosed with SJS, how many of them have a normal level of total protein?
- Evidence：diagnosed with SJS refers to Diagnosis = 'SJS'; normal level of total protein refers to TP > 6.0 and TP < 8.5;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Patient.Diagnosis = 'SJS' AND Laboratory.TP > 6.0 AND Laboratory.TP < 8.5
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.Diagnosis = 'SJS' AND T2.TP > 6.0 AND T2.TP < 8.5
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1291

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many male patients have a normal level of both albumin and total protein?
- Evidence：male refers to Sex = 'M'; normal level of both albumin and total protein refers to ALB > 3.5 and ALB < 5.5 AND TP between 6.0 and 8.5;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Patient.SEX = 'M' AND Laboratory.ALB > 3.5 AND Laboratory.ALB < 5.5 AND Laboratory.TP BETWEEN 6.0 AND 8.5
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.SEX = 'M'  AND T2.ALB > 3.5 AND T2.ALB < 5.5 AND T2.TP BETWEEN 6.0 AND 8.5
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1295

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：Among the patients whose total bilirubin is over the normal range, how many of them have a peripheral pattern observed in the sheet of ANA examination?
- Evidence：total bilirubin is over the normal range refers to `T-BIL` > = 2.0; peripheral pattern is observed in the sheet of ANA examination refers to that ANA Pattern contains 'P';

预测 SQL：

```sql
SELECT COUNT(DISTINCT l.ID) FROM Laboratory l JOIN Examination e ON l.ID = e.ID WHERE l."T-BIL" >= 2.0 AND e."ANA Pattern" LIKE '%P%'
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID INNER JOIN Examination AS T3 ON T1.ID = T3.ID WHERE T2.`T-BIL` >= 2 AND T3.`ANA Pattern` LIKE '%P%'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1297

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：For the patients whose total cholesterol is higher than normal, how many of them have a negative measure of degree of coagulation?
- Evidence：total cholesterol is higher than normal refers to `T-CHO` > = 250; negative measure of degree of coagulation refers to KCT = '-' ;

预测 SQL：

```sql
SELECT COUNT(DISTINCT l.ID) FROM Laboratory l JOIN Examination e ON l.ID = e.ID WHERE l."T-CHO" >= 250 AND e.KCT = '-'
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID INNER JOIN Examination AS T3 ON T1.ID = T3.ID WHERE T2.`T-CHO` >= 250 AND T3.KCT = '-'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1298

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients whose total cholesterol is within the normal range, how many of them have a P pattern observed in the sheet of ANA examination?
- Evidence：total cholesterol is within the normal range refers to `T-CHO` < 250; P pattern observed in the sheet of ANA examination refers to ANA Pattern = 'P';

预测 SQL：

```sql
SELECT COUNT(DISTINCT l.ID) FROM Laboratory l INNER JOIN Examination e ON l.ID = e.ID WHERE l.[T-CHO] < 250 AND e.[ANA Pattern] = 'P'
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID INNER JOIN Examination AS T3 ON T1.ID = T3.ID WHERE T3.`ANA Pattern` = 'P' AND T2.`T-CHO` < 250
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1299

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：Among the patients with the normal level of triglyceride, how many of them have other symptoms observed?
- Evidence：normal level of triglyceride refers to TG < 200; have other symptoms refers to Symptoms is not null;

预测 SQL：

```sql
SELECT COUNT(DISTINCT l.ID) as count FROM Laboratory l JOIN Examination e ON l.ID = e.ID WHERE l.TG < 200 AND e.Symptoms IS NOT NULL
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Examination AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.TG < 200 AND T1.Symptoms IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1300

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：What is the disease name of the patient who has the highest level of triglyceride within the normal range?
- Evidence：disease name referse to Diagnosis; highest level of triglyceride within the normal range refers to MAX(TG < 200);

预测 SQL：

```sql
SELECT T1.Diagnosis FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.TG < 200 ORDER BY T2.TG DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.Diagnosis FROM Examination AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.TG < 200 ORDER BY T2.TG DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1302

- 数据库：`thrombosis_prediction`
- 难度：`challenging`
- 问题：For the patients with a normal range of creatinine phosphokinase, how many of them have a positive measure of degree of coagulation?
- Evidence：normal range of creatinine phosphokinase refers to CPK < 250; positive measure of degree of coagulation refers to KCT = '+' or RVVT = '+' or LAC = '+' ;

预测 SQL：

```sql
SELECT COUNT(DISTINCT l.ID) as patient_count FROM Laboratory l INNER JOIN Examination e ON l.ID = e.ID WHERE l.CPK < 250 AND (e.KCT = '+' OR e.RVVT = '+' OR e.LAC = '+')
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID INNER JOIN Examination AS T3 ON T1.ID = T3.ID WHERE T2.CPK < 250 AND (T3.KCT = '+' OR T3.RVVT = '+' OR T3.LAC = '+')
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1304

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients with a normal blood glucose, how many of them don't have thrombosis?
- Evidence：normal blood glucose refers to GLU < 180; don't have thrombosis refers to Thrombosis = 0;

预测 SQL：

```sql
SELECT COUNT(DISTINCT l.ID) FROM Laboratory l JOIN Examination e ON l.ID = e.ID WHERE l.GLU < 180 AND e.Thrombosis = 0
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID INNER JOIN Examination AS T3 ON T1.ID = T3.ID WHERE T2.GLU < 180 AND T3.Thrombosis = 0
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1305

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：How many patients accepted to the hospital have a normal level of white blood cells?
- Evidence：accepted to the hospital refers to Admission = '+'; normal level of white blood cells refers to WBC between 3.5 and 9.0;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID) FROM Patient JOIN Laboratory ON Patient.ID = Laboratory.ID WHERE Patient.Admission = '+' AND Laboratory.WBC BETWEEN 3.5 AND 9.0
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.WBC BETWEEN 3.5 AND 9 AND T1.Admission = '+'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1306

- 数据库：`thrombosis_prediction`
- 难度：`simple`
- 问题：How many patients diagnosed with SLE have a normal white blood cell level?
- Evidence：diagnosed with SLE refers to Diagnosis = 'SLE'; normal white blood cell level refers to WBC between 3.5 and 9.0;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Patient.ID)
FROM Patient
JOIN Laboratory ON Patient.ID = Laboratory.ID
WHERE Patient.Diagnosis = 'SLE'
  AND Laboratory.WBC >= 3.5
  AND Laboratory.WBC <= 9.0
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T1.Diagnosis = 'SLE' AND T2.WBC BETWEEN 3.5 AND 9
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1308

- 数据库：`thrombosis_prediction`
- 难度：`moderate`
- 问题：Among the patients who have a normal platelet level, how many of them have other symptoms observed?
- Evidence：normal platelet level refers to PLT > 100 and PLT < 400; have other symptoms refers to Diagnosis is not null;

预测 SQL：

```sql
SELECT COUNT(DISTINCT Laboratory.ID) FROM Laboratory INNER JOIN Patient ON Laboratory.ID = Patient.ID WHERE Laboratory.PLT > 100 AND Laboratory.PLT < 400 AND Patient.Diagnosis IS NOT NULL
```

标准 SQL：

```sql
SELECT COUNT(T1.ID) FROM Patient AS T1 INNER JOIN Laboratory AS T2 ON T1.ID = T2.ID WHERE T2.PLT > 100 AND T2.PLT < 400 AND T1.Diagnosis IS NOT NULL
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1318

- 数据库：`student_club`
- 难度：`simple`
- 问题：What is the event that has the highest attendance of the students from the Student_Club?
- Evidence：event with highest attendance refers to MAX(COUNT(link_to_event))

预测 SQL：

```sql
SELECT e.event_name FROM event e JOIN attendance a ON e.event_id = a.link_to_event GROUP BY e.event_id, e.event_name ORDER BY COUNT(a.link_to_event) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.event_name FROM event AS T1 INNER JOIN attendance AS T2 ON T1.event_id = T2.link_to_event GROUP BY T1.event_name ORDER BY COUNT(T2.link_to_event) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1322

- 数据库：`student_club`
- 难度：`moderate`
- 问题：Among the events attended by more than 10 members of the Student_Club, how many of them are meetings?
- Evidence：meetings events refers to type = 'Meeting'; attended by more than 10 members refers to COUNT(event_id) > 10

预测 SQL：

```sql
SELECT COUNT(*) FROM (SELECT e.event_id, e.type FROM event e JOIN attendance a ON e.event_id = a.link_to_event GROUP BY e.event_id HAVING COUNT(a.link_to_member) > 10) AS popular WHERE type = 'Meeting'
```

标准 SQL：

```sql
SELECT T1.event_name FROM event AS T1  INNER JOIN attendance AS T2 ON T1.event_id = T2.link_to_event GROUP BY T1.event_id  HAVING COUNT(T2.link_to_event) > 10 EXCEPT SELECT T1.event_name  FROM event AS T1  WHERE T1.type = 'Meeting'
```

- 预测执行：成功，1 行
- 标准执行：成功，9 行

### question_id=1323

- 数据库：`student_club`
- 难度：`moderate`
- 问题：List all the names of events that had an attendance of over 20 students but were not fundraisers.
- Evidence：name of events refers to event_name; attendance of over 20 students COUNT(event_id) > 20.

预测 SQL：

```sql
SELECT e.event_name FROM event e JOIN attendance a ON e.event_id = a.link_to_event WHERE LOWER(e.event_name) NOT LIKE '%fundraiser%' AND LOWER(e.type) NOT LIKE '%fundraiser%' AND LOWER(e.notes) NOT LIKE '%fundraiser%' GROUP BY e.event_id, e.event_name HAVING COUNT(a.link_to_member) > 20
```

标准 SQL：

```sql
SELECT T1.event_name FROM event AS T1 INNER JOIN attendance AS T2 ON T1.event_id = T2.link_to_event GROUP BY T1.event_id HAVING COUNT(T2.link_to_event) > 20 EXCEPT SELECT T1.event_name FROM event AS T1  WHERE T1.type = 'Fundraiser'
```

- 预测执行：成功，1 行
- 标准执行：成功，8 行

### question_id=1365

- 数据库：`student_club`
- 难度：`simple`
- 问题：What are the expenses of the budget with the lowest remaining?
- Evidence：expense of budget refers to expense_description; lowest remaining refers to MIN(remaining)

预测 SQL：

```sql
SELECT e.expense_description FROM expense e INNER JOIN budget b ON e.link_to_budget = b.budget_id WHERE b.remaining = (SELECT MIN(remaining) FROM budget)
```

标准 SQL：

```sql
SELECT T2.expense_description FROM budget AS T1 INNER JOIN expense AS T2 ON T1.budget_id = T2.link_to_budget ORDER BY T1.remaining LIMIT 1
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=1366

- 数据库：`student_club`
- 难度：`simple`
- 问题：List all the members who attended the event "October Meeting".
- Evidence：'October Meeting' is an event name;

预测 SQL：

```sql
SELECT m.first_name, m.last_name FROM member m JOIN attendance a ON m.member_id = a.link_to_member JOIN event e ON a.link_to_event = e.event_id WHERE e.event_name = 'October Meeting'
```

标准 SQL：

```sql
SELECT DISTINCT T3.member_id FROM event AS T1 INNER JOIN attendance AS T2 ON T1.event_id = T2.link_to_event INNER JOIN member AS T3 ON T2.link_to_member = T3.member_id WHERE T1.event_name = 'October Meeting'
```

- 预测执行：成功，23 行
- 标准执行：成功，23 行

### question_id=1370

- 数据库：`student_club`
- 难度：`simple`
- 问题：List all the expenses incurred by the vice president.
- Evidence：expense refers to expense_description; 'Vice President' is a position of the Student Club

预测 SQL：

```sql
SELECT T1.expense_description FROM expense AS T1 INNER JOIN member AS T2 ON T1.link_to_member = T2.member_id WHERE T2.position = 'Vice President'
```

标准 SQL：

```sql
SELECT T2.expense_id, T2.expense_description FROM member AS T1 INNER JOIN expense AS T2 ON T1.member_id = T2.link_to_member WHERE T1.position = 'Vice President'
```

- 预测执行：成功，11 行
- 标准执行：成功，11 行

### question_id=1388

- 数据库：`student_club`
- 难度：`moderate`
- 问题：Which students manage to generate the highest income. State his/her full name along with the income source.
- Evidence：name of students means the full name; full name refers to first_name, last_name; generate the highest income refers to MAX(income.amount);

预测 SQL：

```sql
SELECT T1.first_name, T1.last_name, T2.source FROM member AS T1 INNER JOIN income AS T2 ON T1.member_id = T2.link_to_member ORDER BY T2.amount DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.first_name, T1.last_name, T2.source FROM member AS T1 INNER JOIN income AS T2 ON T1.member_id = T2.link_to_member GROUP BY T1.first_name, T1.last_name, T2.source ORDER BY SUM(T2.amount) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1391

- 数据库：`student_club`
- 难度：`simple`
- 问题：What is the ratio between students majored in finance and physics?
- Evidence：DIVDE(SUM(major_name = 'Finance'), SUM(major_name = 'Physics'))

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.major_name  =  'Finance' THEN 1 ELSE 0 END) AS REAL) / SUM(CASE WHEN T2.major_name  =  'Physics' THEN 1 ELSE 0 END) FROM member AS T1 INNER JOIN major AS T2 ON T1.link_to_major  =  T2.major_id
```

标准 SQL：

```sql
SELECT SUM(CASE WHEN major_name = 'Finance' THEN 1 ELSE 0 END) / SUM(CASE WHEN major_name = 'Physics' THEN 1 ELSE 0 END) AS ratio FROM major
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1399

- 数据库：`student_club`
- 难度：`moderate`
- 问题：Did Maya Mclean attend the 'Women's Soccer' event?
- Evidence：Maya Mclean is the full name; full name refers to first_name, last_name; 'Women's Soccer' is an event_name

预测 SQL：

```sql
SELECT CASE WHEN COUNT(*) > 0 THEN 'Yes' ELSE 'No' END AS attended FROM attendance a JOIN member m ON a.link_to_member = m.member_id JOIN event e ON a.link_to_event = e.event_id WHERE m.first_name = 'Maya' AND m.last_name = 'Mclean' AND e.event_name = 'Women''s Soccer'
```

标准 SQL：

```sql
SELECT CASE WHEN T3.event_name = 'Women''s Soccer' THEN 'YES' END AS result FROM member AS T1 INNER JOIN attendance AS T2 ON T1.member_id = T2.link_to_member INNER JOIN event AS T3 ON T2.link_to_event = T3.event_id WHERE T1.first_name = 'Maya' AND T1.last_name = 'Mclean'
```

- 预测执行：成功，1 行
- 标准执行：成功，14 行

### question_id=1404

- 数据库：`student_club`
- 难度：`moderate`
- 问题：Identify the type of expenses and their total value approved for 'October Meeting' event.
- Evidence：total value refers to SUM(cost); 'October Meeting' is an event name;

预测 SQL：

```sql
SELECT b.category, SUM(e.cost) AS total_value FROM event ev JOIN budget b ON b.link_to_event = ev.event_id JOIN expense e ON e.link_to_budget = b.budget_id WHERE ev.event_name = 'October Meeting' AND e.approved = 'true' GROUP BY b.category
```

标准 SQL：

```sql
SELECT T1.type, SUM(T3.cost) FROM event AS T1 INNER JOIN budget AS T2 ON T1.event_id = T2.link_to_event INNER JOIN expense AS T3 ON T2.budget_id = T3.link_to_budget WHERE T1.event_name = 'October Meeting'
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=1418

- 数据库：`student_club`
- 难度：`simple`
- 问题：Mention the category of events which were held at MU 215.
- Evidence：held at MU 215 refers to location = 'MU 215'

预测 SQL：

```sql
SELECT DISTINCT type FROM event WHERE location = 'MU 215'
```

标准 SQL：

```sql
SELECT T2.category FROM event AS T1 INNER JOIN budget AS T2 ON T1.event_id = T2.link_to_event WHERE T1.location = 'MU 215'
```

- 预测执行：成功，3 行
- 标准执行：成功，45 行

### question_id=1419

- 数据库：`student_club`
- 难度：`simple`
- 问题：What is the category of event which was taken place in 2020-03-24T12:00:00?
- Evidence：taken place in 2020-03-24T12:00:00 refers to event_date = '2020-03-24T12:00:00'

预测 SQL：

```sql
SELECT type FROM event WHERE event_date = '2020-03-24T12:00:00'
```

标准 SQL：

```sql
SELECT T2.category FROM event AS T1 INNER JOIN budget AS T2 ON T1.event_id = T2.link_to_event WHERE T1.event_date = '2020-03-24T12:00:00'
```

- 预测执行：成功，1 行
- 标准执行：成功，4 行

### question_id=1421

- 数据库：`student_club`
- 难度：`moderate`
- 问题：Calculate the percentage of members who are major Business in the list?
- Evidence：DIVIDE(SUM(position = 'Member' and major_name = 'Business'), COUNT(member_id)) * 100

预测 SQL：

```sql
SELECT SUM(CASE WHEN m.position = 'Member' AND maj.major_name = 'Business' THEN 1.0 ELSE 0.0 END) * 100.0 / COUNT(m.member_id) AS percentage FROM member m LEFT JOIN major maj ON m.link_to_major = maj.major_id
```

标准 SQL：

```sql
SELECT CAST(SUM(CASE WHEN T2.major_name = 'Business' THEN 1 ELSE 0 END) AS REAL) * 100 / COUNT(T1.member_id) FROM member AS T1 INNER JOIN major AS T2 ON T2.major_id = T1.link_to_major WHERE T1.position = 'Member'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1422

- 数据库：`student_club`
- 难度：`simple`
- 问题：State the category of events were held at MU 215.
- Evidence：'MU 215' is the location of event; 

预测 SQL：

```sql
SELECT DISTINCT type FROM event WHERE location = 'MU 215'
```

标准 SQL：

```sql
SELECT DISTINCT T2.category FROM event AS T1 INNER JOIN budget AS T2 ON T1.event_id = T2.link_to_event WHERE T1.location = 'MU 215'
```

- 预测执行：成功，3 行
- 标准执行：成功，4 行

### question_id=1427

- 数据库：`student_club`
- 难度：`moderate`
- 问题：What are the budget category of the events located at MU 215 and a guest speaker type with a 0 budget spent?
- Evidence：budget category refers to category; events located at refers to location; type = 'Guest Speaker'; 0 budget spent refers to spent = 0; 

预测 SQL：

```sql
SELECT T1.category FROM budget AS T1 INNER JOIN event AS T2 ON T1.link_to_event = T2.event_id WHERE T2.location = 'MU 215' AND T2.type = 'Guest Speaker' AND T1.spent = 0
```

标准 SQL：

```sql
SELECT DISTINCT T2.category, T1.type FROM event AS T1 INNER JOIN budget AS T2 ON T1.event_id = T2.link_to_event WHERE T1.location = 'MU 215' AND T2.spent = 0 AND T1.type = 'Guest Speaker'
```

- 预测执行：成功，16 行
- 标准执行：成功，4 行

### question_id=1433

- 数据库：`student_club`
- 难度：`simple`
- 问题：Which countries have zip codes with post office boxes?
- Evidence：zip codes that have post office boxes refers to type = 'PO Box'

预测 SQL：

```sql
SELECT DISTINCT county FROM zip_code WHERE type  =  'PO Box'
```

标准 SQL：

```sql
SELECT DISTINCT county FROM zip_code WHERE type = 'PO Box' AND county IS NOT NULL
```

- 预测执行：成功，1425 行
- 标准执行：成功，1424 行

### question_id=1437

- 数据库：`student_club`
- 难度：`challenging`
- 问题：Which members who were approved from 1/10/2019 to 11/19/2019? Please identify the member who attended the event and the link to their event.
- Evidence：approved from 1/10/2019 to 11/19/2019 refers to approved = 'true' and expense_date BETWEEN '2019-01-10' and '2019-11-19'

预测 SQL：

```sql
SELECT DISTINCT m.first_name, m.last_name, a.link_to_event FROM expense e JOIN member m ON e.link_to_member = m.member_id JOIN attendance a ON a.link_to_member = m.member_id WHERE e.approved = 'true' AND e.expense_date BETWEEN '2019-01-10' AND '2019-11-19'
```

标准 SQL：

```sql
SELECT DISTINCT T1.link_to_member, T3.link_to_event FROM expense AS T1 INNER JOIN member AS T2 ON T1.link_to_member = T2.member_id INNER JOIN attendance AS T3 ON T2.member_id = T3.link_to_member WHERE date(SUBSTR(T1.expense_date, 1, 10)) BETWEEN '2019-01-10' AND '2019-11-19' AND T1.approved = 'true'
```

- 预测执行：成功，46 行
- 标准执行：成功，46 行

### question_id=1450

- 数据库：`student_club`
- 难度：`simple`
- 问题：In the events with more than forty incomes, list the city and country in which the event is happening.
- Evidence：more than fifty incomes refers to income > 40

预测 SQL：

```sql
SELECT DISTINCT z.city, z.county FROM income i JOIN member m ON i.link_to_member = m.member_id JOIN attendance a ON m.member_id = a.link_to_member JOIN zip_code z ON m.zip = z.zip_code WHERE i.amount > 40
```

标准 SQL：

```sql
SELECT DISTINCT T3.city, T3.county FROM income AS T1 INNER JOIN member AS T2 ON T1.link_to_member = T2.member_id INNER JOIN zip_code AS T3 ON T3.zip_code = T2.zip WHERE T1.amount > 40
```

- 预测执行：成功，28 行
- 标准执行：成功，31 行

### question_id=1451

- 数据库：`student_club`
- 难度：`challenging`
- 问题：Among the members who incurred expenses in more than one event, who paid the most amount?
- Evidence：paid the most amount refers to for expense incurred in more than one event refers to MAX(cost where COUNT(event_id) > 1)

预测 SQL：

```sql
SELECT m.first_name, m.last_name FROM expense e JOIN budget b ON e.link_to_budget = b.budget_id JOIN member m ON e.link_to_member = m.member_id GROUP BY e.link_to_member HAVING COUNT(DISTINCT b.link_to_event) > 1 ORDER BY SUM(e.cost) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.member_id FROM expense AS T1 INNER JOIN member AS T2 ON T1.link_to_member = T2.member_id INNER JOIN budget AS T3 ON T1.link_to_budget = T3.budget_id INNER JOIN event AS T4 ON T3.link_to_event = T4.event_id GROUP BY T2.member_id HAVING COUNT(DISTINCT T4.event_id) > 1 ORDER BY SUM(T1.cost) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1453

- 数据库：`student_club`
- 难度：`moderate`
- 问题：List the name of events with less than average parking cost.
- Evidence：name of events refers to event_name; less than average parking cost refers to cost < DIVIDE(SUM(cost), COUNT(event_id)) where category = 'Parking'

预测 SQL：

```sql
SELECT T1.event_name FROM event AS T1 JOIN budget AS T2 ON T2.link_to_event = T1.event_id WHERE T2.category = 'Parking' AND T2.spent < (SELECT SUM(spent) * 1.0 / COUNT(link_to_event) FROM budget WHERE category = 'Parking')
```

标准 SQL：

```sql
SELECT T1.event_name FROM event AS T1 INNER JOIN budget AS T2 ON T1.event_id = T2.link_to_event INNER JOIN expense AS T3 ON T2.budget_id = T3.link_to_budget WHERE T2.category = 'Parking' AND T3.cost < (SELECT AVG(cost) FROM expense)
```

- 预测执行：成功，4 行
- 标准执行：成功，3 行

### question_id=1454

- 数据库：`student_club`
- 难度：`moderate`
- 问题：What is the percentage of the cost for the meeting events?
- Evidence：meeting events refers to type = 'Meeting'; percentage = DIVIDE( SUM(cost), COUNT(event_id)) * 100

预测 SQL：

```sql
SELECT SUM(b.spent) * 100.0 / COUNT(e.event_id) AS percentage FROM event e JOIN budget b ON e.event_id = b.link_to_event WHERE e.type = 'Meeting'
```

标准 SQL：

```sql
SELECT SUM(CASE WHEN T1.type = 'Meeting' THEN T3.cost ELSE 0 END) * 100 / SUM(T3.cost) FROM event AS T1 INNER JOIN budget AS T2 ON T1.event_id = T2.link_to_event INNER JOIN expense AS T3 ON T2.budget_id = T3.link_to_budget
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1456

- 数据库：`student_club`
- 难度：`moderate`
- 问题：List the full name of the top five members who spend the most money in the descending order of spending.
- Evidence：full name refers to first_name, last_name; spend the most money refers to MAX(expense.cost)

预测 SQL：

```sql
SELECT m.first_name, m.last_name FROM member m JOIN expense e ON m.member_id = e.link_to_member GROUP BY m.member_id ORDER BY MAX(e.cost) DESC LIMIT 5
```

标准 SQL：

```sql
SELECT T3.first_name, T3.last_name FROM expense AS T1 INNER JOIN budget AS T2 ON T1.link_to_budget = T2.budget_id INNER JOIN member AS T3 ON T1.link_to_member = T3.member_id ORDER BY T2.spent DESC LIMIT 5
```

- 预测执行：成功，3 行
- 标准执行：成功，5 行

### question_id=1458

- 数据库：`student_club`
- 难度：`moderate`
- 问题：Calculate the difference in the percentage of members in New Jersey and Vermont.
- Evidence：SUBTRACT( DIVIDE( SUM(state = 'New Jersey'), COUNT(position = 'Member')), DIVIDE( SUM(state = 'Vermont'), COUNT(position = 'Member')) )

预测 SQL：

```sql
SELECT 1.0 * SUM(CASE WHEN z.state = 'New Jersey' THEN 1 ELSE 0 END) / COUNT(*) - 1.0 * SUM(CASE WHEN z.state = 'Vermont' THEN 1 ELSE 0 END) / COUNT(*) AS difference FROM member m JOIN zip_code z ON m.zip = z.zip_code WHERE m.position = 'Member'
```

标准 SQL：

```sql
SELECT CAST((SUM(CASE WHEN T2.state = 'New Jersey' THEN 1 ELSE 0 END) - SUM(CASE WHEN T2.state = 'Vermont' THEN 1 ELSE 0 END)) AS REAL) * 100 / COUNT(T1.member_id) AS diff FROM member AS T1 INNER JOIN zip_code AS T2 ON T2.zip_code = T1.zip
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1477

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Which year recorded the most gas use paid in EUR?
- Evidence：-

预测 SQL：

```sql
SELECT strftime('%Y', Date) AS year FROM transactions_1k JOIN customers ON transactions_1k.CustomerID = customers.CustomerID WHERE customers.Currency = 'EUR' GROUP BY strftime('%Y', Date) ORDER BY SUM(Amount) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT SUBSTRING(T2.Date, 1, 4) FROM customers AS T1 INNER JOIN yearmonth AS T2 ON T1.CustomerID = T2.CustomerID WHERE T1.Currency = 'EUR' GROUP BY SUBSTRING(T2.Date, 1, 4) ORDER BY SUM(T2.Consumption) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1480

- 数据库：`debit_card_specializing`
- 难度：`moderate`
- 问题：What was the gas consumption peak month for SME customers in 2013?
- Evidence：Year 2013 can be presented as Between 201301 And 201312; The first 4 strings of the Date values in the yearmonth table can represent year; The 5th and 6th string of the date can refer to month.

预测 SQL：

```sql
SELECT T1.Date FROM yearmonth AS T1 INNER JOIN customers AS T2 ON T1.CustomerID = T2.CustomerID WHERE T2.Segment = 'SME' AND T1.Date BETWEEN '201301' AND '201312' GROUP BY T1.Date ORDER BY SUM(T1.Consumption) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT SUBSTR(T2.Date, 5, 2) FROM customers AS T1 INNER JOIN yearmonth AS T2 ON T1.CustomerID = T2.CustomerID WHERE SUBSTR(T2.Date, 1, 4) = '2013' AND T1.Segment = 'SME' GROUP BY SUBSTR(T2.Date, 5, 2) ORDER BY SUM(T2.Consumption) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1481

- 数据库：`debit_card_specializing`
- 难度：`challenging`
- 问题：What is the difference in the annual average consumption of the customers with the least amount of consumption paid in CZK for 2013 between SME and LAM, LAM and KAM, and KAM and SME?
- Evidence：annual average consumption of customer with the lowest consumption in each segment = total consumption per year / the number of customer with lowest consumption in each segment; Difference in annual average = SME's annual average - LAM's annual average; Difference in annual average = LAM's annual average - KAM's annual average; Year 2013 can be presented as Between 201301 And 201312; The first 4 strings of the Date values in the yearmonth table can represent year.

预测 SQL：

```sql
WITH customer_consumption AS ( SELECT c.Segment, ym.CustomerID, SUM(ym.Consumption) as total_consumption FROM yearmonth ym JOIN customers c ON ym.CustomerID = c.CustomerID WHERE c.Currency = 'CZK' AND ym.Date BETWEEN '201301' AND '201312' GROUP BY c.Segment, ym.CustomerID ), min_per_segment AS ( SELECT Segment, MIN(total_consumption) as min_consumption FROM customer_consumption GROUP BY Segment ), lowest_customers AS ( SELECT cc.Segment, cc.total_consumption FROM customer_consumption cc JOIN min_per_segment ms ON cc.Segment = ms.Segment AND cc.total_consumption = ms.min_consumption ), segment_avg AS ( SELECT Segment, SUM(total_consumption) * 1.0 / COUNT(*) as avg_consumption FROM lowest_customers GROUP BY Segment ) SELECT (SELECT avg_consumption FROM segment_avg WHERE Segment = 'SME') - (SELECT avg_consumption FROM segment_avg WHERE Segment = 'LAM') AS SME_LAM, (SELECT avg_consumption FROM segment_avg WHERE Segment = 'LAM') - (SELECT avg_consumption FROM segment_avg WHERE Segment = 'KAM') AS LAM_KAM, (SELECT avg_consumption FROM segment_avg WHERE Segment = 'KAM') - (SELECT avg_consumption FROM segment_avg WHERE Segment = 'SME') AS KAM_SME
```

标准 SQL：

```sql
SELECT CAST(SUM(IIF(T1.Segment = 'SME', T2.Consumption, 0)) AS REAL) / COUNT(T1.CustomerID) - CAST(SUM(IIF(T1.Segment = 'LAM', T2.Consumption, 0)) AS REAL) / COUNT(T1.CustomerID) , CAST(SUM(IIF(T1.Segment = 'LAM', T2.Consumption, 0)) AS REAL) / COUNT(T1.CustomerID) - CAST(SUM(IIF(T1.Segment = 'KAM', T2.Consumption, 0)) AS REAL) / COUNT(T1.CustomerID) , CAST(SUM(IIF(T1.Segment = 'KAM', T2.Consumption, 0)) AS REAL) / COUNT(T1.CustomerID) - CAST(SUM(IIF(T1.Segment = 'SME', T2.Consumption, 0)) AS REAL) / COUNT(T1.CustomerID) FROM customers AS T1 INNER JOIN yearmonth AS T2 ON T1.CustomerID = T2.CustomerID WHERE T1.Currency = 'CZK' AND T2.Consumption = ( SELECT MIN(Consumption) FROM yearmonth ) AND T2.Date BETWEEN 201301 AND 201312
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1482

- 数据库：`debit_card_specializing`
- 难度：`challenging`
- 问题：Which of the three segments—SME, LAM and KAM—has the biggest and lowest percentage increases in consumption paid in EUR between 2012 and 2013?
- Evidence：Increase or Decrease = consumption for 2013 - consumption for 2012; Percentage of Increase = (Increase or Decrease / consumption for 2013) * 100%; The first 4 strings of the Date values in the yearmonth table can represent year

预测 SQL：

```sql
WITH segment_pct AS (
  SELECT c.Segment,
    ((SUM(CASE WHEN ym.Date LIKE '2013%' THEN ym.Consumption ELSE 0 END) - SUM(CASE WHEN ym.Date LIKE '2012%' THEN ym.Consumption ELSE 0 END)) * 100.0 / SUM(CASE WHEN ym.Date LIKE '2013%' THEN ym.Consumption ELSE 0 END)) as pct_increase
  FROM yearmonth ym
  JOIN customers c ON ym.CustomerID = c.CustomerID
  WHERE c.Currency = 'EUR' AND (ym.Date LIKE '2012%' OR ym.Date LIKE '2013%')
  GROUP BY c.Segment
)
SELECT Segment FROM segment_pct WHERE pct_increase = (SELECT MAX(pct_increase) FROM segment_pct)
UNION ALL
SELECT Segment FROM segment_pct WHERE pct_increase = (SELECT MIN(pct_increase) FROM segment_pct)
```

标准 SQL：

```sql
SELECT CAST((SUM(IIF(T1.Segment = 'SME' AND T2.Date LIKE '2013%', T2.Consumption, 0)) - SUM(IIF(T1.Segment = 'SME' AND T2.Date LIKE '2012%', T2.Consumption, 0))) AS FLOAT) * 100 / SUM(IIF(T1.Segment = 'SME' AND T2.Date LIKE '2012%', T2.Consumption, 0)), CAST(SUM(IIF(T1.Segment = 'LAM' AND T2.Date LIKE '2013%', T2.Consumption, 0)) - SUM(IIF(T1.Segment = 'LAM' AND T2.Date LIKE '2012%', T2.Consumption, 0)) AS FLOAT) * 100 / SUM(IIF(T1.Segment = 'LAM' AND T2.Date LIKE '2012%', T2.Consumption, 0)) , CAST(SUM(IIF(T1.Segment = 'KAM' AND T2.Date LIKE '2013%', T2.Consumption, 0)) - SUM(IIF(T1.Segment = 'KAM' AND T2.Date LIKE '2012%', T2.Consumption, 0)) AS FLOAT) * 100 / SUM(IIF(T1.Segment = 'KAM' AND T2.Date LIKE '2012%', T2.Consumption, 0)) FROM customers AS T1 INNER JOIN yearmonth AS T2 ON T1.CustomerID = T2.CustomerID
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=1490

- 数据库：`debit_card_specializing`
- 难度：`moderate`
- 问题：How many percent of LAM customer consumed more than 46.73?
- Evidence：Percentage of LAM customer consumed more than 46.73 = (Total no. of LAM customers who consumed more than 46.73 / Total no. of LAM customers) * 100.

预测 SQL：

```sql
SELECT CAST(SUM(CASE WHEN total_cons > 46.73 THEN 1 ELSE 0 END) AS REAL) * 100.0 / COUNT(*) FROM (SELECT c.CustomerID, SUM(ym.Consumption) as total_cons FROM customers c JOIN yearmonth ym ON c.CustomerID = ym.CustomerID WHERE c.Segment = 'LAM' GROUP BY c.CustomerID)
```

标准 SQL：

```sql
SELECT CAST(SUM(IIF(T2.Consumption > 46.73, 1, 0)) AS FLOAT) * 100 / COUNT(T1.CustomerID) FROM customers AS T1 INNER JOIN yearmonth AS T2 ON T1.CustomerID = T2.CustomerID WHERE T1.Segment = 'LAM'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1491

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Which country has more "value for money" gas stations? Please give a total number of "value for money" gas stations in each country.
- Evidence：-

预测 SQL：

```sql
SELECT Country, COUNT(*) AS total FROM gasstations WHERE Segment = 'Value for money' GROUP BY Country ORDER BY total DESC
```

标准 SQL：

```sql
SELECT Country , ( SELECT COUNT(GasStationID) FROM gasstations WHERE Segment = 'Value for money' ) FROM gasstations WHERE Segment = 'Value for money' GROUP BY Country ORDER BY COUNT(GasStationID) DESC LIMIT 1
```

- 预测执行：成功，2 行
- 标准执行：成功，1 行

### question_id=1496

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Which client segment consumed the least in September 2013?
- Evidence：September 2013 refers to yearmonth.date = '201309'

预测 SQL：

```sql
SELECT c.Segment FROM yearmonth ym JOIN customers c ON ym.CustomerID = c.CustomerID WHERE ym.Date = '201309' GROUP BY c.Segment ORDER BY SUM(ym.Consumption) ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.Segment FROM customers AS T1 INNER JOIN yearmonth AS T2 ON T1.CustomerID = T2.CustomerID WHERE T2.Date = '201309' GROUP BY T1.CustomerID ORDER BY SUM(T2.Consumption) ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1498

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：What is the highest monthly consumption in the year 2012?
- Evidence：The first 4 strings of the Date values in the yearmonth table can represent year; The 5th and 6th string of the date can refer to month.

预测 SQL：

```sql
SELECT MAX(Consumption) FROM yearmonth WHERE Date LIKE '2012%'
```

标准 SQL：

```sql
SELECT SUM(Consumption) FROM yearmonth WHERE SUBSTR(Date, 1, 4) = '2012' GROUP BY SUBSTR(Date, 5, 2) ORDER BY SUM(Consumption) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1503

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Please list the product description of the products bought in transactions in euro.
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT p.Description FROM transactions_1k t JOIN customers c ON t.CustomerID = c.CustomerID JOIN products p ON t.ProductID = p.ProductID WHERE c.Currency = 'EUR'
```

标准 SQL：

```sql
SELECT DISTINCT T1.ProductID, T3.Description FROM transactions_1k AS T1 INNER JOIN customers AS T2 ON T1.CustomerID = T2.CustomerID INNER JOIN products AS T3 ON T1.ProductID = T3.ProductID WHERE T2.Currency = 'EUR'
```

- 预测执行：成功，7 行
- 标准执行：成功，7 行

### question_id=1505

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Among the customers who paid in euro, how many of them have a monthly consumption of over 1000?
- Evidence：Pays in euro = Currency = 'EUR'.

预测 SQL：

```sql
SELECT COUNT(DISTINCT c.CustomerID) FROM customers c JOIN yearmonth ym ON c.CustomerID = ym.CustomerID WHERE c.Currency = 'EUR' AND ym.Consumption > 1000
```

标准 SQL：

```sql
SELECT COUNT(*) FROM yearmonth AS T1 INNER JOIN customers AS T2 ON T1.CustomerID = T2.CustomerID WHERE T2.Currency = 'EUR' AND T1.Consumption > 1000.00
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1510

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：What is the average total price of the transactions taken place in gas stations in the Czech Republic?
- Evidence：Gas station in the Czech Republic implies that Country = 'CZE'

预测 SQL：

```sql
SELECT AVG(T1.Amount * T1.Price) FROM transactions_1k AS T1 INNER JOIN gasstations AS T2 ON T1.GasStationID = T2.GasStationID WHERE T2.Country = 'CZE'
```

标准 SQL：

```sql
SELECT AVG(T1.Price) FROM transactions_1k AS T1 INNER JOIN gasstations AS T2 ON T1.GasStationID = T2.GasStationID WHERE T2.Country = 'CZE'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1511

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：For the customers who paid in the euro, what is their average total price of the transactions?
- Evidence：-

预测 SQL：

```sql
SELECT AVG(T1.Amount * T1.Price) AS avg_total_price FROM transactions_1k AS T1 INNER JOIN customers AS T2 ON T1.CustomerID = T2.CustomerID WHERE T2.Currency = 'EUR'
```

标准 SQL：

```sql
SELECT AVG(T1.Price) FROM transactions_1k AS T1 INNER JOIN gasstations AS T2 ON T1.GasStationID = T2.GasStationID INNER JOIN customers AS T3 ON T1.CustomerID = T3.CustomerID WHERE T3.Currency = 'EUR'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1512

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Which customer paid the most in 2012/8/25?
- Evidence：'2012/8/25' can be represented by '2012-08-25'

预测 SQL：

```sql
SELECT CustomerID FROM transactions_1k WHERE Date = '2012-08-25' GROUP BY CustomerID ORDER BY SUM(Amount * Price) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT CustomerID FROM transactions_1k WHERE Date = '2012-08-25' GROUP BY CustomerID ORDER BY SUM(Price) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1520

- 数据库：`debit_card_specializing`
- 难度：`moderate`
- 问题：For the customer who paid 124.05 in 2012/8/24, how much did he/she spend during the January of 2012? And what is the date and expenses exactly?
- Evidence：'2012/8/24' can be represented by '2012-08-24'; expense and the consumption has the similar meaning.

预测 SQL：

```sql
SELECT ym.Consumption, ym.Date FROM yearmonth ym WHERE ym.CustomerID IN (SELECT t.CustomerID FROM transactions_1k t WHERE t.Date = '2012-08-24' AND t.Price = 124.05) AND ym.Date = '201201'
```

标准 SQL：

```sql
SELECT T1.CustomerID, T2.Date, T2.Consumption FROM transactions_1k AS T1 INNER JOIN yearmonth AS T2 ON T1.CustomerID = T2.CustomerID WHERE T1.Date = '2012-08-24' AND T1.Price = 124.05 AND T2.Date = '201201'
```

- 预测执行：成功，2 行
- 标准执行：成功，2 行

### question_id=1525

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：What is the percentage of the customers who used EUR in 2012/8/25?
- Evidence：'2012/8/25' can be represented by '2012-08-25'

预测 SQL：

```sql
SELECT CAST(COUNT(DISTINCT CASE WHEN c.Currency = 'EUR' THEN t.CustomerID END) AS REAL) * 100.0 / COUNT(DISTINCT t.CustomerID) AS percentage FROM transactions_1k t JOIN customers c ON t.CustomerID = c.CustomerID WHERE t.Date = '2012-08-25'
```

标准 SQL：

```sql
SELECT CAST(SUM(IIF(T2.Currency = 'EUR', 1, 0)) AS FLOAT) * 100 / COUNT(T1.CustomerID) FROM transactions_1k AS T1 INNER JOIN customers AS T2 ON T1.CustomerID = T2.CustomerID WHERE T1.Date = '2012-08-25'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1527

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Which gas station has the highest amount of revenue?
- Evidence：-

预测 SQL：

```sql
SELECT t.GasStationID FROM transactions_1k t GROUP BY t.GasStationID ORDER BY SUM(t.Amount * t.Price) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT GasStationID FROM transactions_1k GROUP BY GasStationID ORDER BY SUM(Price) DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1529

- 数据库：`debit_card_specializing`
- 难度：`moderate`
- 问题：What is the amount spent by customer "38508" at the gas stations? How much had the customer spent in January 2012?
- Evidence：January 2012 refers to the Date value = '201201'

预测 SQL：

```sql
SELECT (SELECT SUM(Amount * Price) FROM transactions_1k WHERE CustomerID = 38508) as total_spent, (SELECT Consumption FROM yearmonth WHERE CustomerID = 38508 AND Date = '201201') as Consumption
```

标准 SQL：

```sql
SELECT SUM(T1.Price) , SUM(IIF(T3.Date = '201201', T1.Price, 0)) FROM transactions_1k AS T1 INNER JOIN gasstations AS T2 ON T1.GasStationID = T2.GasStationID INNER JOIN yearmonth AS T3 ON T1.CustomerID = T3.CustomerID WHERE T1.CustomerID = '38508'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=1530

- 数据库：`debit_card_specializing`
- 难度：`simple`
- 问题：Which are the top five best selling products? Please state the full name of them.
- Evidence：Description of products contains full name

预测 SQL：

```sql
SELECT p.Description FROM transactions_1k t JOIN products p ON t.ProductID = p.ProductID GROUP BY p.ProductID ORDER BY SUM(t.Amount) DESC LIMIT 5
```

标准 SQL：

```sql
SELECT T2.Description FROM transactions_1k AS T1 INNER JOIN products AS T2 ON T1.ProductID = T2.ProductID ORDER BY T1.Amount DESC LIMIT 5
```

- 预测执行：成功，5 行
- 标准执行：成功，5 行

### question_id=1531

- 数据库：`debit_card_specializing`
- 难度：`moderate`
- 问题：Who is the top spending customer and how much is the average price per single item purchased by this customer? What currency was being used?
- Evidence：average price per single item = Total(price) / Total(amount)

预测 SQL：

```sql
SELECT t.CustomerID, SUM(t.Price) * 1.0 / SUM(t.Amount) AS AvgPricePerItem, c.Currency FROM transactions_1k t JOIN customers c ON t.CustomerID = c.CustomerID GROUP BY t.CustomerID ORDER BY SUM(t.Amount * t.Price) DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.CustomerID, SUM(T2.Price / T2.Amount), T1.Currency FROM customers AS T1 INNER JOIN transactions_1k AS T2 ON T1.CustomerID = T2.CustomerID WHERE T2.CustomerID = ( SELECT CustomerID FROM yearmonth ORDER BY Consumption DESC LIMIT 1 ) GROUP BY T2.CustomerID, T1.Currency
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行
