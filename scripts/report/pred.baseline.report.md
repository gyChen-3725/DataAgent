# BIRD 评测报告

- 生成时间：2026-08-19 16:59:39
- 数据目录：`D:/download/dev/dev_20240627`
- 评测接口：`/bird/eval/baseline`

## 分数

| 难度 | 题数 | 正确题数 | EX |
| --- | ---: | ---: | ---: |
| simple | 73 | 49 | 67.12 |
| moderate | 39 | 20 | 51.28 |
| challenging | 8 | 1 | 12.50 |
| total | 120 | 70 | 58.33 |

## 运行摘要

- 评分题数：120
- 生成失败：0
- 错题数量：50
- 生成 SQL 累计耗时：118m02s（并发执行，非墙钟时间）

## 生成失败

无。

## 错题分析

### question_id=15

- 数据库：`california_schools`
- 难度：`simple`
- 问题：Which active district has the highest average score in Reading?
- Evidence：-

预测 SQL：

```sql
SELECT s.District FROM satscores AS sc JOIN schools AS s ON sc.cds = s.CDSCode WHERE s.StatusType = 'Active' AND sc.rtype = 'D' ORDER BY sc.AvgScrRead DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T1.District FROM schools AS T1 INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T1.StatusType = 'Active' ORDER BY T2.AvgScrRead DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=16

- 数据库：`california_schools`
- 难度：`simple`
- 问题：How many schools in merged Alameda have number of test takers less than 100?
- Evidence：-

预测 SQL：

```sql
SELECT COUNT(DISTINCT s.CDSCode) AS num_schools FROM schools s JOIN satscores sc ON s.CDSCode = sc.cds WHERE s.County = 'Alameda' AND s.StatusType = 'Merged' AND sc.NumTstTakr < 100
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
SELECT RANK() OVER (ORDER BY s.AvgScrWrite DESC) AS "rank", s.AvgScrWrite, sc.CharterNum FROM satscores AS s JOIN schools AS sc ON s.cds = sc.CDSCode WHERE s.AvgScrWrite > 499 AND sc.CharterNum IS NOT NULL ORDER BY "rank"
```

标准 SQL：

```sql
SELECT CharterNum, AvgScrWrite, RANK() OVER (ORDER BY AvgScrWrite DESC) AS WritingScoreRank FROM schools AS T1  INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T2.AvgScrWrite > 499 AND CharterNum is not null
```

- 预测执行：成功，50 行
- 标准执行：成功，50 行

### question_id=18

- 数据库：`california_schools`
- 难度：`simple`
- 问题：How many schools in Fresno (directly funded) have number of test takers not more than 250?
- Evidence：-

预测 SQL：

```sql
SELECT COUNT(*) FROM schools AS s JOIN satscores AS sc ON s.CDSCode = sc.cds WHERE s.City = 'Fresno' AND s.FundingType = 'Directly funded' AND sc.NumTstTakr <= 250
```

标准 SQL：

```sql
SELECT COUNT(T1.CDSCode) FROM frpm AS T1 INNER JOIN satscores AS T2 ON T1.CDSCode = T2.cds WHERE T1.`Charter Funding Type` = 'Directly funded' AND T1.`County Name` = 'Fresno' AND T2.NumTstTakr <= 250
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=22

- 数据库：`california_schools`
- 难度：`simple`
- 问题：Which school in Contra Costa has the highest number of test takers?
- Evidence：-

预测 SQL：

```sql
SELECT sat.sname FROM satscores AS sat JOIN schools AS sch ON sat.cds = sch.CDSCode WHERE sch.County = 'Contra Costa' AND sch.School IS NOT NULL AND sch.School <> '' ORDER BY sat.NumTstTakr DESC LIMIT 1
```

标准 SQL：

```sql
SELECT sname FROM satscores WHERE cname = 'Contra Costa' AND sname IS NOT NULL ORDER BY NumTstTakr DESC LIMIT 1
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=24

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：Give the names of the schools with the percent eligible for free meals in K-12 is more than 0.1 and test takers whose test score is greater than or equal to 1500?
- Evidence：Percent eligible for free meals = Free Meal Count (K-12) / Total (Enrollment (K-12)

预测 SQL：

```sql
SELECT s."School" FROM schools AS s WHERE s."School" IS NOT NULL AND EXISTS (SELECT 1 FROM frpm AS f WHERE f."CDSCode" = s."CDSCode" AND f."Enrollment (K-12)" > 0 AND (f."Free Meal Count (K-12)" * 1.0) / f."Enrollment (K-12)" > 0.1) AND EXISTS (SELECT 1 FROM satscores AS sc WHERE sc."cds" = s."CDSCode" AND sc."NumGE1500" > 0)
```

标准 SQL：

```sql
SELECT T2.`School Name` FROM satscores AS T1 INNER JOIN frpm AS T2 ON T1.cds = T2.CDSCode WHERE CAST(T2.`Free Meal Count (K-12)` AS REAL) / T2.`Enrollment (K-12)` > 0.1 AND T1.NumGE1500 > 0
```

- 预测执行：成功，1048 行
- 标准执行：成功，1068 行

### question_id=25

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：Name schools in Riverside which the average of average math score for SAT is grater than 400, what is the funding type of these schools?
- Evidence：Average of average math = sum(average math scores) / count(schools).

预测 SQL：

```sql
SELECT s.School AS School, s.FundingType AS FundingType FROM schools AS s JOIN satscores AS sc ON s.CDSCode = sc.cds WHERE s.City = 'Riverside' AND s.School IS NOT NULL GROUP BY s.CDSCode, s.School, s.FundingType HAVING AVG(sc.AvgScrMath) > 400
```

标准 SQL：

```sql
SELECT T1.sname, T2.`Charter Funding Type` FROM satscores AS T1 INNER JOIN frpm AS T2 ON T1.cds = T2.CDSCode WHERE T2.`District Name` LIKE 'Riverside%' GROUP BY T1.sname, T2.`Charter Funding Type` HAVING CAST(SUM(T1.AvgScrMath) AS REAL) / COUNT(T1.cds) > 400
```

- 预测执行：成功，7 行
- 标准执行：成功，6 行

### question_id=26

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：State the names and full communication address of high schools in Monterey which has more than 800 free or reduced price meals for ages 15-17?
- Evidence：Full communication address should include Street, City, State and zip code if any.

预测 SQL：

```sql
SELECT s.School, s.Street, s.City, s.State, s.Zip FROM schools AS s JOIN frpm AS f ON s.CDSCode = f.CDSCode WHERE s.City = 'Monterey' AND s.SOCType = 'High Schools (Public)' AND f."FRPM Count (Ages 5-17)" > 800
```

标准 SQL：

```sql
SELECT T1.`School Name`, T2.Street, T2.City, T2.State, T2.Zip FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.County = 'Monterey' AND T1.`Free Meal Count (Ages 5-17)` > 800 AND T1.`School Type` = 'High Schools (Public)'
```

- 预测执行：成功，0 行
- 标准执行：成功，5 行

### question_id=27

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the average score in writing for the schools that were opened after 1991 or closed before 2000? List the school names along with the score. Also, list the communication number of the schools if there is any.
- Evidence：Communication number refers to phone number.

预测 SQL：

```sql
SELECT s.School, sc.AvgScrWrite, s.Phone FROM schools s JOIN satscores sc ON s.CDSCode = sc.cds WHERE (CAST(substr(s.OpenDate, 1, 4) AS INTEGER) > 1991) OR (s.ClosedDate IS NOT NULL AND s.ClosedDate <> '' AND CAST(substr(s.ClosedDate, 1, 4) AS INTEGER) < 2000)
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
WITH locally_funded AS (SELECT schools.`School`, schools.`DOCType`, (frpm.`Enrollment (K-12)` - frpm.`Enrollment (Ages 5-17)`) AS difference FROM frpm JOIN schools ON frpm.`CDSCode` = schools.`CDSCode` WHERE frpm.`Charter Funding Type` = 'Locally funded') SELECT `School`, `DOCType` FROM locally_funded WHERE difference > (SELECT AVG(difference) FROM locally_funded)
```

标准 SQL：

```sql
SELECT T2.School, T2.DOC FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.FundingType = 'Locally funded' AND (T1.`Enrollment (K-12)` - T1.`Enrollment (Ages 5-17)`) > (SELECT AVG(T3.`Enrollment (K-12)` - T3.`Enrollment (Ages 5-17)`) FROM frpm AS T3 INNER JOIN schools AS T4 ON T3.CDSCode = T4.CDSCode WHERE T4.FundingType = 'Locally funded')
```

- 预测执行：成功，49 行
- 标准执行：成功，57 行

### question_id=33

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：If there are any, what are the websites address of the schools with a free meal count of 1,900-2,000 to students aged 5-17? Include the name of the school.
- Evidence：-

预测 SQL：

```sql
SELECT s.Website, s.School FROM schools AS s JOIN frpm AS f ON s.CDSCode = f.CDSCode WHERE f."Free Meal Count (Ages 5-17)" BETWEEN 1900 AND 2000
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
WITH top_school AS (SELECT cds FROM satscores WHERE rtype = 'S' ORDER BY NumGE1500 DESC LIMIT 1) SELECT s.AdmFName1 || ' ' || s.AdmLName1 AS full_name_1, s.AdmFName2 || ' ' || s.AdmLName2 AS full_name_2, s.AdmFName3 || ' ' || s.AdmLName3 AS full_name_3 FROM schools s JOIN top_school ts ON s.CDSCode = ts.cds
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
SELECT s.Street, s.City, s.Zip, s.State FROM schools s JOIN satscores sc ON s.CDSCode = sc.cds WHERE sc.NumTstTakr > 0 AND sc.sname IS NOT NULL AND sc.sname <> '' ORDER BY (1.0 * sc.NumGE1500 / sc.NumTstTakr) ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.Street, T2.City, T2.State, T2.Zip FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode ORDER BY CAST(T1.NumGE1500 AS REAL) / T1.NumTstTakr ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=38

- 数据库：`california_schools`
- 难度：`simple`
- 问题：What are the webpages for the Los Angeles County school that has between 2,000 and 3,000 test takers?
- Evidence：-

预测 SQL：

```sql
SELECT s.Website FROM schools AS s JOIN satscores AS t ON s.CDSCode = t.cds WHERE s.County = 'Los Angeles' AND t.NumTstTakr BETWEEN 2000 AND 3000 AND s.School IS NOT NULL
```

标准 SQL：

```sql
SELECT T2.Website FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T1.NumTstTakr BETWEEN 2000 AND 3000 AND T2.County = 'Los Angeles'
```

- 预测执行：成功，0 行
- 标准执行：成功，3 行

### question_id=41

- 数据库：`california_schools`
- 难度：`simple`
- 问题：List the names of virtual schools that are among the top 5 in their respective counties based on average reading scores.
- Evidence：Exclusively virtual refers to Virtual = 'F'; respective counties means PARTITION BY County

预测 SQL：

```sql
WITH virtual_schools AS (SELECT s.School AS School, s.County, sa.AvgScrRead FROM schools s JOIN satscores sa ON s.CDSCode = sa.cds WHERE s.Virtual = 'F') SELECT School FROM (SELECT School, ROW_NUMBER() OVER (PARTITION BY County ORDER BY AvgScrRead DESC) AS rn FROM virtual_schools) ranked WHERE rn <= 5
```

标准 SQL：

```sql
SELECT School FROM (SELECT T2.School,T1.AvgScrRead, RANK() OVER (PARTITION BY T2.County ORDER BY T1.AvgScrRead DESC) AS rnk FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T2.Virtual = 'F' ) ranked_schools WHERE rnk <= 5
```

- 预测执行：成功，31 行
- 标准执行：成功，34 行

### question_id=49

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：Which different county has the most number of closed schools? Please provide the name of each school as well as the closure date.
- Evidence：Closure date and closed date are synonyms; 'Closed' was mentioned in schools.StatusType.

预测 SQL：

```sql
WITH county_counts AS (SELECT County, COUNT(*) AS closed_count FROM schools WHERE StatusType = 'Closed' GROUP BY County) SELECT s.County, s.School, s.ClosedDate FROM schools s JOIN county_counts c ON s.County = c.County WHERE s.StatusType = 'Closed' AND c.closed_count = (SELECT MAX(closed_count) FROM county_counts) ORDER BY s.School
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
SELECT s.MailStrAbr, s.School FROM schools s JOIN satscores sc ON s.CDSCode = sc.cds WHERE sc.AvgScrRead IS NOT NULL ORDER BY sc.AvgScrRead ASC LIMIT 1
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
SELECT COALESCE(SUM(ss.NumTstTakr), 0) AS total_test_takers FROM satscores ss JOIN schools sc ON ss.cds = sc.CDSCode WHERE sc.MailCity = 'Fresno'
```

标准 SQL：

```sql
SELECT T1.NumTstTakr FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode WHERE T2.MailCity = 'Fresno'
```

- 预测执行：成功，1 行
- 标准执行：成功，32 行

### question_id=59

- 数据库：`california_schools`
- 难度：`simple`
- 问题：What is the website for the schools under the administrations of Mike Larson and Dante Alvarez?
- Evidence：-

预测 SQL：

```sql
SELECT Website FROM schools WHERE (AdmFName1 = 'Mike' AND AdmLName1 = 'Larson' AND AdmFName2 = 'Dante' AND AdmLName2 = 'Alvarez') OR (AdmFName1 = 'Dante' AND AdmLName1 = 'Alvarez' AND AdmFName2 = 'Mike' AND AdmLName2 = 'Larson')
```

标准 SQL：

```sql
SELECT Website FROM schools WHERE (AdmFName1 = 'Mike' AND AdmLName1 = 'Larson') OR (AdmFName1 = 'Dante' AND AdmLName1 = 'Alvarez')
```

- 预测执行：成功，0 行
- 标准执行：成功，2 行

### question_id=63

- 数据库：`california_schools`
- 难度：`simple`
- 问题：In chartered schools with charter number 00D2, what are the names of all the administrators? Include the name of the school and the city to which it belongs
- Evidence：Chartered schools refer to Charter = 1 in the table schools; Full name refers to first name, last name

预测 SQL：

```sql
SELECT School, City, TRIM(COALESCE(AdmFName1, '') || ' ' || COALESCE(AdmLName1, '')) AS Administrator1, TRIM(COALESCE(AdmFName2, '') || ' ' || COALESCE(AdmLName2, '')) AS Administrator2, TRIM(COALESCE(AdmFName3, '') || ' ' || COALESCE(AdmLName3, '')) AS Administrator3 FROM schools WHERE Charter = 1 AND CharterNum = '00D2'
```

标准 SQL：

```sql
SELECT AdmFName1, AdmLName1, School, City FROM schools WHERE Charter = 1 AND CharterNum = '00D2'
```

- 预测执行：成功，8 行
- 标准执行：成功，8 行

### question_id=65

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the ratio in percentage of Santa Clara County schools that are locally funded compared to all other types of charter school funding?
- Evidence：Ratio in percentage = (count(locally funded schools in Santa Clara) / count(all funding type schools in Santa Clara) * 100%

预测 SQL：

```sql
SELECT (COUNT(CASE WHEN FundingType = 'Locally funded' THEN 1 END) * 100.0 / COUNT(*)) AS ratio_percentage FROM schools WHERE County = 'Santa Clara' AND FundingType IN ('Directly funded', 'Locally funded', 'Not in CS funding model')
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
SELECT f."Enrollment (Ages 5-17)" FROM frpm AS f JOIN schools AS s ON f."CDSCode" = s."CDSCode" WHERE f."Academic Year" = '2014-2015' AND s."EdOpsCode" = 'SSS' AND s."City" = 'Fremont' AND s."School" LIKE '%Fremont%'
```

标准 SQL：

```sql
SELECT T1.`Enrollment (Ages 5-17)` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.EdOpsCode = 'SSS' AND T2.City = 'Fremont' AND T1.`Academic Year` BETWEEN 2014 AND 2015
```

- 预测执行：成功，1 行
- 标准执行：成功，2 行

### question_id=73

- 数据库：`california_schools`
- 难度：`simple`
- 问题：What is the free or reduced price meal count for ages 5 to 17 in the Youth Authority School with a mailing street address of PO Box 1040?
- Evidence：-

预测 SQL：

```sql
SELECT f.`FRPM Count (Ages 5-17)` FROM frpm AS f JOIN schools AS s ON f.`CDSCode` = s.`CDSCode` WHERE s.`MailStrAbr` = 'PO Box 1040' AND s.`SOCType` = 'Youth Authority Facilities (CEA)'
```

标准 SQL：

```sql
SELECT T1.`FRPM Count (Ages 5-17)` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.MailStreet = 'PO Box 1040' AND T2.SOCType = 'Youth Authority Facilities'
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=76

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the city location of the high school level school with Lunch Provision 2 whose lowest grade is 9 and the highest grade is 12 in the county of Merced?
- Evidence：High school can be represented as EILCode = 'HS'

预测 SQL：

```sql
SELECT DISTINCT s.City FROM schools s JOIN frpm f ON s.CDSCode = f.CDSCode WHERE s.EILCode = 'HS' AND f.NSLP Provision Status = 'Lunch Provision 2' AND f.Low Grade = '9' AND f.High Grade = '12' AND s.County = 'Merced'
```

标准 SQL：

```sql
SELECT T2.City FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T1.`NSLP Provision Status` = 'Lunch Provision 2' AND T2.County = 'Merced' AND T1.`Low Grade` = 9 AND T1.`High Grade` = 12 AND T2.EILCode = 'HS'
```

- 预测执行：`OperationalError: near "Provision": syntax error`
- 标准执行：成功，1 行

### question_id=77

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：Which schools served a grade span of Kindergarten to 9th grade in the county of Los Angeles and what is its Percent (%) Eligible FRPM (Ages 5-17)?
- Evidence：Percent (%) Eligible FRPM (Ages 5-17) can be acquired by `FRPM Count (Ages 5-17)` / `Enrollment (Ages 5-17)` * 100

预测 SQL：

```sql
SELECT s.School, f."Percent (%) Eligible FRPM (Ages 5-17)" FROM schools AS s JOIN frpm AS f ON s.CDSCode = f.CDSCode WHERE s.County = 'Los Angeles' AND s.GSserved = 'K-9'
```

标准 SQL：

```sql
SELECT T2.School, T1.`FRPM Count (Ages 5-17)` * 100 / T1.`Enrollment (Ages 5-17)` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.County = 'Los Angeles' AND T2.GSserved = 'K-9'
```

- 预测执行：成功，2 行
- 标准执行：成功，2 行

### question_id=81

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：In which city can you find the school in the state of California with the lowest latitude coordinates and what is its lowest grade? Indicate the school name.
- Evidence：State of California refers to state = 'CA'

预测 SQL：

```sql
SELECT s.City, f."Low Grade", s.School FROM schools s JOIN frpm f ON s.CDSCode = f.CDSCode WHERE s.State = 'CA' AND s.Latitude IS NOT NULL ORDER BY s.Latitude ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.City, T1.`Low Grade`, T1.`School Name` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.State = 'CA' ORDER BY T2.Latitude ASC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=83

- 数据库：`california_schools`
- 难度：`challenging`
- 问题：Of the schools that offers a magnet program serving a grade span of Kindergarten to 8th grade, how many offers Multiple Provision Types? List the number of cities that offers a Kindergarten to 8th grade span and indicate how many schools are there serving such grade span for each city.
- Evidence：Kindergarten to 8th grade refers to K-8; 'Offers a magnet program' means Magnet = 1; Multiple Provision Types refers to `NSLP Provision Status` = 'Multiple Provision Types'

预测 SQL：

```sql
WITH multiple_provision AS (SELECT COUNT(DISTINCT s.CDSCode) AS cnt FROM schools s JOIN frpm f ON s.CDSCode = f.CDSCode WHERE s.Magnet = 1 AND s.GSserved = 'K-8' AND f.`NSLP Provision Status` = 'Multiple Provision Types') SELECT (SELECT cnt FROM multiple_provision) AS multiple_provision_school_count, s.City, COUNT(DISTINCT s.CDSCode) AS school_count FROM schools s WHERE s.GSserved = 'K-8' GROUP BY s.City ORDER BY s.City
```

标准 SQL：

```sql
SELECT T2.City, COUNT(T2.CDSCode) FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.Magnet = 1 AND T2.GSoffered = 'K-8' AND T1.`NSLP Provision Status` = 'Multiple Provision Types' GROUP BY T2.City
```

- 预测执行：成功，455 行
- 标准执行：成功，1 行

### question_id=85

- 数据库：`california_schools`
- 难度：`moderate`
- 问题：What is the Percent (%) Eligible Free (K-12) in the school administered by an administrator whose first name is Alusine. List the district code of the school.
- Evidence：Percent (%) Eligible Free (K-12) = `Free Meal Count (K-12)` / `Enrollment (K-12)` * 100%

预测 SQL：

```sql
SELECT f.`Percent (%) Eligible Free (K-12)`, f.`District Code` FROM frpm AS f JOIN schools AS s ON f.CDSCode = s.CDSCode WHERE s.AdmFName1 = 'Alusine' OR s.AdmFName2 = 'Alusine'
```

标准 SQL：

```sql
SELECT T1.`Free Meal Count (K-12)` * 100 / T1.`Enrollment (K-12)`, T1.`District Code` FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.AdmFName1 = 'Alusine'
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
SELECT AdmEmail1 FROM schools WHERE County = 'San Bernardino' AND City = 'San Bernardino' AND District = 'San Bernardino City Unified' AND date(OpenDate) BETWEEN '2009-01-01' AND '2010-12-31' AND SOC = '62' AND DOC = '54' AND AdmEmail1 IS NOT NULL AND AdmEmail1 <> ''
```

标准 SQL：

```sql
SELECT T2.AdmEmail1, T2.AdmEmail2 FROM frpm AS T1 INNER JOIN schools AS T2 ON T1.CDSCode = T2.CDSCode WHERE T2.County = 'San Bernardino' AND T2.City = 'San Bernardino' AND T2.DOC = 54 AND strftime('%Y', T2.OpenDate) BETWEEN '2009' AND '2010' AND T2.SOC = 62
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=88

- 数据库：`california_schools`
- 难度：`simple`
- 问题：What is the administrator's email address for the school with the highest number of test takers who received SAT scores of at least 1500?Provide the name of the school.
- Evidence：-

预测 SQL：

```sql
SELECT s.AdmEmail1, s.School FROM satscores AS sc JOIN schools AS s ON sc.cds = s.CDSCode WHERE sc.rtype = 'S' ORDER BY sc.NumGE1500 DESC LIMIT 1
```

标准 SQL：

```sql
SELECT T2.AdmEmail1, T2.School FROM satscores AS T1 INNER JOIN schools AS T2 ON T1.cds = T2.CDSCode ORDER BY T1.NumGE1500 DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=90

- 数据库：`financial`
- 难度：`simple`
- 问题：How many accounts who have region in Prague are eligible for loans?
- Evidence：A3 contains the data of region

预测 SQL：

```sql
SELECT COUNT(DISTINCT a.account_id) FROM account a JOIN district d ON a.district_id = d.district_id WHERE d.A3 = 'Prague' AND EXISTS (SELECT 1 FROM loan l WHERE l.account_id = a.account_id AND l.status = 'A')
```

标准 SQL：

```sql
SELECT COUNT(T1.account_id) FROM account AS T1 INNER JOIN loan AS T2 ON T1.account_id = T2.account_id INNER JOIN district AS T3 ON T1.district_id = T3.district_id WHERE T3.A3 = 'Prague'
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
WITH target_clients AS (SELECT c.client_id FROM client c JOIN district d ON c.district_id = d.district_id WHERE c.gender = 'F' AND c.birth_date = (SELECT MIN(birth_date) FROM client WHERE gender = 'F') AND d.A11 = (SELECT MIN(A11) FROM district)) SELECT DISTINCT a.account_id, (SELECT MAX(A11) - MIN(A11) FROM district) AS gap FROM account a JOIN disp dp ON a.account_id = dp.account_id JOIN target_clients tc ON dp.client_id = tc.client_id
```

标准 SQL：

```sql
SELECT T1.account_id , ( SELECT MAX(A11) - MIN(A11) FROM district ) FROM account AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id INNER JOIN disp AS T3 ON T1.account_id = T3.account_id INNER JOIN client AS T4 ON T3.client_id = T4.client_id WHERE T2.district_id = ( SELECT district_id FROM client WHERE gender = 'F' ORDER BY birth_date ASC LIMIT 1 ) ORDER BY T2.A11 DESC LIMIT 1
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=95

- 数据库：`financial`
- 难度：`moderate`
- 问题：List out the account numbers of clients who are youngest and have highest average salary?
- Evidence：If the person A's birthdate < B's birthdate, it means that person B is younger than person A; A11 refers to average salary

预测 SQL：

```sql
SELECT DISTINCT d.account_id FROM disp d JOIN client c ON d.client_id = c.client_id JOIN district dt ON c.district_id = dt.district_id WHERE c.birth_date = (SELECT MAX(birth_date) FROM client) AND dt.A11 = (SELECT MAX(A11) FROM district) ORDER BY d.account_id
```

标准 SQL：

```sql
SELECT T1.account_id  FROM account AS T1 INNER JOIN disp AS T2 ON T1.account_id = T2.account_id INNER JOIN client AS T3 ON T2.client_id = T3.client_id INNER JOIN district AS T4 on T4.district_id = T1.district_id WHERE T2.client_id = ( SELECT client_id FROM client ORDER BY birth_date DESC LIMIT 1) GROUP BY T4.A11, T1.account_id
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=98

- 数据库：`financial`
- 难度：`moderate`
- 问题：Among the accounts who have approved loan date in 1997, list out the accounts that have the lowest approved amount and choose weekly issuance statement.
- Evidence：'POPLATEK TYDNE' stands for weekly issuance

预测 SQL：

```sql
SELECT a.account_id FROM account a WHERE a.frequency = 'POPLATEK TYDNE' AND a.account_id IN (SELECT l.account_id FROM loan l WHERE l.date LIKE '97%' AND l.amount = (SELECT MIN(amount) FROM loan WHERE date LIKE '97%'))
```

标准 SQL：

```sql
SELECT T2.account_id FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id WHERE STRFTIME('%Y', T1.date) = '1997' AND T2.frequency = 'POPLATEK TYDNE' ORDER BY T1.amount LIMIT 1
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=99

- 数据库：`financial`
- 难度：`moderate`
- 问题：Among the accounts who have loan validity more than 12 months, list out the accounts that have the highest approved amount and have account opening date in 1993.
- Evidence：Loan validity more than 12 months refers to duration > 12

预测 SQL：

```sql
WITH target_accounts AS (SELECT l.amount, a.account_id FROM account a JOIN loan l ON a.account_id = l.account_id WHERE l.duration > 12 AND substr(a.date, 1, 2) = '93') SELECT DISTINCT account_id FROM target_accounts WHERE amount = (SELECT MAX(amount) FROM target_accounts) ORDER BY account_id
```

标准 SQL：

```sql
SELECT T1.account_id FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id WHERE STRFTIME('%Y', T2.date) = '1993' AND T1.duration > 12 ORDER BY T1.amount DESC LIMIT 1
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=100

- 数据库：`financial`
- 难度：`moderate`
- 问题：Among the account opened, how many female customers who were born before 1950 and stayed in Sokolov?
- Evidence：Customers refer to clients; Female refers to gender = 'F'; Names of districts appear in column A2

预测 SQL：

```sql
SELECT COUNT(DISTINCT c.client_id) AS customer_count FROM client c JOIN district d ON c.district_id = d.district_id JOIN disp di ON c.client_id = di.client_id WHERE c.gender = 'F' AND substr(c.birth_date, 1, 2) < '50' AND d.A2 = 'Sokolov'
```

标准 SQL：

```sql
SELECT COUNT(T2.client_id) FROM district AS T1 INNER JOIN client AS T2 ON T1.district_id = T2.district_id WHERE T2.gender = 'F' AND STRFTIME('%Y', T2.birth_date) < '1950' AND T1.A2 = 'Sokolov'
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
SELECT DISTINCT account_id FROM trans WHERE date = (SELECT MIN(date) FROM trans WHERE substr(date, 1, 2) = '95') AND substr(date, 1, 2) = '95' ORDER BY account_id
```

标准 SQL：

```sql
SELECT account_id FROM trans WHERE STRFTIME('%Y', date) = '1995' ORDER BY date ASC LIMIT 1
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=102

- 数据库：`financial`
- 难度：`simple`
- 问题：State different accounts who have account opening date before 1997 and own an amount of money greater than 3000USD
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT a.account_id FROM account a JOIN trans t ON a.account_id = t.account_id WHERE substr(a.date, 1, 2) < '97' AND t.balance > 3000
```

标准 SQL：

```sql
SELECT DISTINCT T2.account_id FROM trans AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id WHERE STRFTIME('%Y', T2.date) < '1997' AND T1.amount > 3000
```

- 预测执行：成功，4500 行
- 标准执行：成功，3591 行

### question_id=103

- 数据库：`financial`
- 难度：`simple`
- 问题：Which client issued his/her card in 1994/3/3, give his/her client id.
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT c.client_id FROM card AS ca JOIN disp AS d ON ca.disp_id = d.disp_id JOIN client AS c ON d.client_id = c.client_id WHERE ca.issued = '940303'
```

标准 SQL：

```sql
SELECT T2.client_id FROM client AS T1 INNER JOIN disp AS T2 ON T1.client_id = T2.client_id INNER JOIN card AS T3 ON T2.disp_id = T3.disp_id WHERE T3.issued = '1994-03-03'
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=104

- 数据库：`financial`
- 难度：`simple`
- 问题：The transaction of 840 USD happened in 1998/10/14, when was this account opened?
- Evidence：-

预测 SQL：

```sql
SELECT DISTINCT a.date FROM trans AS t JOIN account AS a ON t.account_id = a.account_id WHERE t.amount = 840 AND t.date = '981014'
```

标准 SQL：

```sql
SELECT T1.date FROM account AS T1 INNER JOIN trans AS T2 ON T1.account_id = T2.account_id WHERE T2.amount = 840 AND T2.date = '1998-10-14'
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=105

- 数据库：`financial`
- 难度：`simple`
- 问题：There was a loan approved in 1994/8/25, where was that account opened, give the district Id of the branch.
- Evidence：-

预测 SQL：

```sql
SELECT a.district_id FROM loan l JOIN account a ON l.account_id = a.account_id WHERE l.date = '940825'
```

标准 SQL：

```sql
SELECT T1.district_id FROM account AS T1 INNER JOIN loan AS T2 ON T1.account_id = T2.account_id WHERE T2.date = '1994-08-25'
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=108

- 数据库：`financial`
- 难度：`simple`
- 问题：For the client who applied the biggest loan, what was his/her first amount of transaction after opened the account?
- Evidence：-

预测 SQL：

```sql
WITH biggest_loan AS (SELECT account_id FROM loan ORDER BY amount DESC LIMIT 1) SELECT t.amount FROM trans t JOIN account a ON a.account_id = t.account_id JOIN biggest_loan bl ON bl.account_id = t.account_id WHERE t.date > a.date ORDER BY t.date ASC, t.trans_id ASC LIMIT 1
```

标准 SQL：

```sql
SELECT T3.amount FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN trans AS T3 ON T2.account_id = T3.account_id ORDER BY T1.amount DESC, T3.date ASC LIMIT 1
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
SELECT COUNT(DISTINCT c.client_id) AS count FROM account a JOIN disp d ON a.account_id = d.account_id JOIN client c ON d.client_id = c.client_id JOIN district di ON a.district_id = di.district_id WHERE di.A2 = 'Jesenik' AND c.gender = 'F' AND d.type = 'OWNER'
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
SELECT DISTINCT d.disp_id FROM disp d JOIN trans t ON d.account_id = t.account_id WHERE t.amount = 5100 AND t.date = '980902'
```

标准 SQL：

```sql
SELECT T1.disp_id FROM disp AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN trans AS T3 ON T2.account_id = T3.account_id WHERE T3.date='1997-08-20' AND T3.amount = 5100
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=111

- 数据库：`financial`
- 难度：`simple`
- 问题：How many accounts were opened in Litomerice in 1996?
- Evidence：A2 refers to district name; Litomerice is one of district names.

预测 SQL：

```sql
SELECT COUNT(*) AS count FROM account JOIN district ON account.district_id = district.district_id WHERE district.A2 = 'Litomerice' AND substr(account.date, 1, 2) = '96'
```

标准 SQL：

```sql
SELECT COUNT(T2.account_id) FROM district AS T1 INNER JOIN account AS T2 ON T1.district_id = T2.district_id WHERE STRFTIME('%Y', T2.date) = '1996' AND T1.A2 = 'Litomerice'
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=113

- 数据库：`financial`
- 难度：`simple`
- 问题：For the client who applied 98832 USD loan in 1996/1/3, when was his/her birthday?
- Evidence：-

预测 SQL：

```sql
SELECT c.birth_date FROM loan l JOIN disp d ON l.account_id = d.account_id JOIN client c ON d.client_id = c.client_id WHERE l.amount = 98832 AND l.date = '960103' AND d.type = 'OWNER'
```

标准 SQL：

```sql
SELECT T4.birth_date FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN disp AS T3 ON T2.account_id = T3.account_id INNER JOIN client AS T4 ON T3.client_id = T4.client_id WHERE T1.date = '1996-01-03' AND T1.amount = 98832
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=115

- 数据库：`financial`
- 难度：`challenging`
- 问题：For the branch which located in the south Bohemia with biggest number of inhabitants, what is the percentage of the male clients?
- Evidence：Percentage of the male clients = DIVIDE(COUNT(male clients), COUNT(clients)) * 100; Male refers to gender = 'M', A3 is the region name. A4 contains the information about inhabitants.

预测 SQL：

```sql
WITH target_district AS (SELECT district_id FROM district WHERE A3 = 'south Bohemia' ORDER BY CAST(A4 AS INTEGER) DESC LIMIT 1) SELECT 100.0 * SUM(CASE WHEN c.gender = 'M' THEN 1 ELSE 0 END) / COUNT(*) AS percentage_of_male_clients FROM client c JOIN target_district t ON c.district_id = t.district_id
```

标准 SQL：

```sql
SELECT CAST(SUM(T1.gender = 'M') AS REAL) * 100 / COUNT(T1.client_id) FROM client AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id WHERE T2.A3 = 'south Bohemia' GROUP BY T2.A4 ORDER BY T2.A4 DESC LIMIT 1
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=116

- 数据库：`financial`
- 难度：`challenging`
- 问题：For the client whose loan was approved first in 1993/7/5, what is the increase rate of his/her account balance from 1993/3/22 to 1998/12/27?
- Evidence：Increase rate of his/her account balance = [(balance of date A - balance of date B) / balance of Date B] * 100%

预测 SQL：

```sql
WITH target_loan AS (SELECT account_id FROM loan WHERE date = '930705' ORDER BY loan_id ASC LIMIT 1), start_balance AS (SELECT balance FROM trans WHERE account_id = (SELECT account_id FROM target_loan) AND date <= '930322' ORDER BY date DESC, trans_id DESC LIMIT 1), end_balance AS (SELECT balance FROM trans WHERE account_id = (SELECT account_id FROM target_loan) AND date <= '981227' ORDER BY date DESC, trans_id DESC LIMIT 1) SELECT ((e.balance - s.balance) * 100.0 / s.balance) AS increase_rate FROM start_balance s, end_balance e
```

标准 SQL：

```sql
SELECT CAST((SUM(IIF(T3.date = '1998-12-27', T3.balance, 0)) - SUM(IIF(T3.date = '1993-03-22', T3.balance, 0))) AS REAL) * 100 / SUM(IIF(T3.date = '1993-03-22', T3.balance, 0)) FROM loan AS T1 INNER JOIN account AS T2 ON T1.account_id = T2.account_id INNER JOIN trans AS T3 ON T3.account_id = T2.account_id WHERE T1.date = '1993-07-05'
```

- 预测执行：成功，0 行
- 标准执行：成功，1 行

### question_id=118

- 数据库：`financial`
- 难度：`moderate`
- 问题：For loan amount less than USD100,000, what is the percentage of accounts that is still running with no issue.
- Evidence：Status = 'C' stands for running contract, ok so far; Percentage of accounts by condition = [(total(amount) & condition) / (total amount)] * 100.

预测 SQL：

```sql
SELECT 100.0 * SUM(CASE WHEN status = 'C' THEN amount ELSE 0 END) / SUM(amount) AS percentage FROM loan WHERE amount < 100000
```

标准 SQL：

```sql
SELECT CAST(SUM(status = 'C') AS REAL) * 100 / COUNT(account_id) FROM loan WHERE amount < 100000
```

- 预测执行：成功，1 行
- 标准执行：成功，1 行

### question_id=119

- 数据库：`financial`
- 难度：`moderate`
- 问题：For accounts in 1993 with statement issued after transaction, list the account ID, district name and district region.
- Evidence：Records about district names could be found in A2; A3 contains the information about regions. 'POPLATEK PO OBRATU' stands for issuance after transaction

预测 SQL：

```sql
SELECT a.account_id, d.A2, d.A3 FROM account a JOIN district d ON a.district_id = d.district_id WHERE a.frequency = 'POPLATEK PO OBRATU' AND substr(a.date, 1, 2) = '93'
```

标准 SQL：

```sql
SELECT T1.account_id, T2.A2, T2.A3 FROM account AS T1 INNER JOIN district AS T2 ON T1.district_id = T2.district_id WHERE T1.frequency = 'POPLATEK PO OBRATU' AND STRFTIME('%Y', T1.date)= '1993'
```

- 预测执行：成功，0 行
- 标准执行：成功，21 行
