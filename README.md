# JPA N+1 문제와 Hibernate의 4가지 해결책

> 이 프로젝트는 JPA에서 발생하는 N+1 문제를 직접 코드로 확인하고,
> Hibernate가 공식 문서에서 제시하는 4가지 해결책을 각각 적용해 학습하는 예시입니다.

---

## 목차

1. [프로젝트 구조](#1-프로젝트-구조)
2. [도메인 모델](#2-도메인-모델)
3. [JPA가 LAZY를 기본으로 선택한 이유](#3-jpa가-lazy를-기본으로-선택한-이유)
4. [N+1 문제란?](#4-n1-문제란)
5. [EAGER LOADING의 함정: 왜 해결책이 될 수 없는가](#5-eager-loading의-함정-왜-해결책이-될-수-없는가)
6. [해결책 1: JOIN FETCH](#6-해결책-1-join-fetch)
7. [해결책 2: @EntityGraph](#7-해결책-2-entitygraph)
8. [해결책 3: @BatchSize](#8-해결책-3-batchsize)
9. [해결책 4: @Fetch(FetchMode.SUBSELECT)](#9-해결책-4-fetchfetchmodesubselect)
10. [4가지 해결책 비교 요약](#10-4가지-해결책-비교-요약)

---

## 1. 프로젝트 구조

```
src/
└── main/java/com/jpa/problems/
│   ├── problem/                       # N+1 문제 발생 예시
│   │   ├── Team.java
│   │   ├── Member.java
│   │   ├── TeamRepository.java
│   │   └── MemberRepository.java
│   └── solution/
│       ├── joinfetch/                 # 해결책 1: JOIN FETCH
│       ├── entitygraph/               # 해결책 2: @EntityGraph
│       ├── batchsize/                 # 해결책 3: @BatchSize
│       └── subselect/                 # 해결책 4: @Fetch(SUBSELECT)
└── test/java/com/jpa/problems/
    ├── problem/NPlusOneProblemTest.java
    └── solution/
        ├── JoinFetchSolutionTest.java
        ├── EntityGraphSolutionTest.java
        ├── BatchSizeSolutionTest.java
        └── SubselectSolutionTest.java
```

---

## 2. 도메인 모델

예시는 **Team(1) : Member(N)** 단방향 OneToMany 관계를 사용합니다.

```
Team ──────< Member
 id           id
 name         name
              team_id (FK)
```

- 팀(Team) 3개, 각 팀에 멤버(Member) 3명 = 총 9명
- `Team.members`는 `FetchType.LAZY` (기본값)

---

## 3. JPA가 LAZY를 기본으로 선택한 이유

N+1 문제를 이해하려면 먼저 JPA가 왜 기본값을 LAZY로 설계했는지를 알아야 합니다.

### 핵심 원칙: 필요하지 않은 데이터는 가져오지 않는다

하나의 API가 Team 목록만 반환해야 한다고 가정합니다.

```java
// 팀 목록 API — members는 필요 없음
List<Team> teams = teamRepository.findAll();
return teams.stream().map(t -> new TeamDto(t.getId(), t.getName())).toList();
```

만약 기본값이 EAGER라면, members를 쓰지도 않는데 매 요청마다 DB에서 멤버 데이터를 전부 가져옵니다. **사용하지 않을 데이터를 위해 메모리와 DB 자원을 낭비**하는 것입니다.

LAZY는 "지금 당장 필요하지 않으면 가져오지 말라"는 원칙을 구현한 기본값입니다.

### FetchType 기본값은 연관관계 다중성에 따라 다르다

JPA 명세는 연관관계의 **다중성(cardinality)** 에 따라 서로 다른 기본값을 적용합니다.

| 어노테이션 | 기본 FetchType | 이유 |
|---|---|---|
| `@ManyToOne` | **EAGER** | 항상 단일 행 → JOIN 비용 예측 가능 |
| `@OneToOne` | **EAGER** | 항상 단일 행 → JOIN 비용 예측 가능 |
| `@OneToMany` | **LAZY** | 컬렉션 → 행 수를 컴파일 타임에 알 수 없음 |
| `@ManyToMany` | **LAZY** | 컬렉션 → 행 수를 컴파일 타임에 알 수 없음 |

`@ManyToOne`은 JOIN 결과가 항상 1행이기 때문에 EAGER로 설정해도 쿼리 비용이 예측 가능합니다. 반면 `@OneToMany`는 연결된 자식이 0개일 수도, 100만 개일 수도 있습니다. 이 불확실성 때문에 LAZY가 기본값입니다.

### LAZY는 개발자에게 "선택"을 위임한다

```java
// LAZY(기본): 필요한 경우에만 명시적으로 로딩 전략을 선택
teamRepository.findAll();               // members 로딩 안 함
teamRepository.findAllWithMembers();    // 개발자가 명시적으로 JOIN FETCH 선택
```

N+1이 발생한다는 것은 곧 **"이 연관관계의 로딩 전략을 아직 결정하지 않았다"** 는 신호입니다. JPA는 그 결정을 개발자에게 돌려줍니다.

---

## 4. N+1 문제란?

### 원인

JPA는 연관 컬렉션을 **지연 로딩(LAZY)** 으로 설정하면, 각 엔티티의 컬렉션에 처음 접근하는 시점에 별도의 SELECT 쿼리를 실행합니다.

> *"Use a secondary select to load a single associated entity or collection, at some point after an initial query is executed."*
>
> — Hibernate, [`FetchMode.SELECT` Javadoc](https://docs.hibernate.org/orm/6.4/javadocs/org/hibernate/annotations/FetchMode.html)

이 방식은 단일 엔티티를 다룰 때는 문제가 없지만, **N개의 엔티티 목록을 조회한 후 각 엔티티의 컬렉션에 접근**하면 N번의 추가 쿼리가 발생합니다.

### 발생 코드

```java
// Team.java (problem 패키지)
@OneToMany(mappedBy = "team", fetch = FetchType.LAZY) // ← 기본값
private List<Member> members = new ArrayList<>();
```

```java
// TeamRepository.java
public interface TeamRepository extends JpaRepository<Team, Long> {
    // 표준 findAll() 사용
}
```

```java
// 서비스 또는 테스트 코드
List<Team> teams = teamRepository.findAll(); // 쿼리 1번

teams.forEach(team -> {
    team.getMembers().size();                // 팀마다 쿼리 1번씩 → N번
});
```

### 실제 실행 SQL

```sql
-- 1번: 팀 전체 조회
SELECT t1_0.id, t1_0.name FROM p_team t1_0

-- 2번: 팀1의 멤버 조회
SELECT m1_0.team_id, m1_0.id, m1_0.name FROM p_member m1_0 WHERE m1_0.team_id = 1

-- 3번: 팀2의 멤버 조회
SELECT m1_0.team_id, m1_0.id, m1_0.name FROM p_member m1_0 WHERE m1_0.team_id = 2

-- 4번: 팀3의 멤버 조회
SELECT m1_0.team_id, m1_0.id, m1_0.name FROM p_member m1_0 WHERE m1_0.team_id = 3

-- 합계: 1 + N(3) = 4번
-- 팀이 1,000개라면? → 1,001번
```

### 테스트로 확인

```java
// NPlusOneProblemTest.java
@Test
void n_plus_one_문제_발생() {
    List<Team> teams = teamRepository.findAll();       // 1번 쿼리

    teams.stream()
         .flatMap(team -> team.getMembers().stream()); // N번 쿼리 발생

    // Hibernate Statistics로 쿼리 횟수 검증
    assertThat(stats.getPrepareStatementCount()).isEqualTo(4); // 1 + N(3)
}
```

---

## 5. EAGER LOADING의 함정: 왜 해결책이 될 수 없는가

N+1 문제를 처음 접하면 자연스럽게 드는 생각이 있습니다.

> *"LAZY라서 문제가 생기는 거니까, EAGER로 바꾸면 해결되는 것 아닌가?"*

이것은 **잘못된 접근**입니다.

### EAGER도 @OneToMany에서는 N+1이 발생한다

```java
// 나이브한 시도: EAGER로 변경
@OneToMany(mappedBy = "team", fetch = FetchType.EAGER) // LAZY → EAGER
private List<Member> members = new ArrayList<>();
```

Hibernate 6는 `@OneToMany`에 EAGER를 설정해도 `findAll()` 같은 bulk 조회에서 JOIN을 사용하지 않고 **N번의 별도 SELECT를 자동으로 실행**합니다.

```sql
-- EAGER 설정 후 findAll() 호출 결과
SELECT t1_0.id, t1_0.name FROM p_team t1_0          -- 팀 조회 (1번)

-- 영속성 컨텍스트가 각 Team의 members를 즉시 로딩
SELECT m1_0.team_id, ... FROM p_member WHERE team_id = 1  -- 자동 실행
SELECT m1_0.team_id, ... FROM p_member WHERE team_id = 2  -- 자동 실행
SELECT m1_0.team_id, ... FROM p_member WHERE team_id = 3  -- 자동 실행

-- 합계: 여전히 1 + N = 4번
```

LAZY와 차이는 단 하나입니다. N+1이 **개발자가 컬렉션에 접근하는 코드를 작성했을 때** 발생하는 것이 아니라, **엔티티가 로딩되는 즉시 자동으로** 발생한다는 것입니다. 쿼리 횟수는 동일합니다.

### EAGER는 오히려 더 위험하다

**① 쿼리가 눈에 보이지 않는다**

LAZY는 `team.getMembers()`를 호출하는 코드를 보면 "여기서 쿼리가 나가겠구나"를 예측할 수 있습니다. EAGER는 어디서 쿼리가 발생하는지 추적이 어렵습니다. 성능 문제가 생겨도 원인을 찾기 힘듭니다.

**② 필요 없는 데이터도 항상 로딩된다**

```java
// 팀 이름만 필요한 API — members는 전혀 필요 없음
String teamName = teamRepository.findById(1L).get().getName();
//                                                   ↑
//   EAGER 설정 시 이 한 줄을 위해 members 전체가 로딩됨
```

**③ 연관관계가 깊어질수록 폭발적으로 나빠진다**

```java
@Entity
public class Team {
    @OneToMany(fetch = EAGER) private List<Member> members;
    @OneToMany(fetch = EAGER) private List<Order> orders;
    @OneToMany(fetch = EAGER) private List<Notice> notices;
}
```

`findAll()` 한 줄이 실제로 실행하는 쿼리:

```sql
SELECT * FROM team                           -- 1번
SELECT * FROM member  WHERE team_id = 1      -- ┐
SELECT * FROM orders  WHERE team_id = 1      -- ├ 컬렉션 3개 × N팀 = 3N번
SELECT * FROM notices WHERE team_id = 1      -- ┘
SELECT * FROM member  WHERE team_id = 2
SELECT * FROM orders  WHERE team_id = 2
SELECT * FROM notices WHERE team_id = 2
...
-- 합계: 1 + 3N번
```

API가 늘어나고 연관관계가 복잡해질수록 `EAGER`는 감당할 수 없는 수의 쿼리를 만들어냅니다.

### EAGER vs 4가지 해결책 핵심 비교

| | EAGER | JOIN FETCH | @EntityGraph | @BatchSize | SUBSELECT |
|---|:---:|:---:|:---:|:---:|:---:|
| **N+1 해결** | ❌ | ✅ | ✅ | ✅ | ✅ |
| **적용 범위** | 전역 (모든 쿼리) | 특정 쿼리 | 특정 쿼리 | 전역 (최적화) | 전역 (최적화) |
| **쿼리 가시성** | 낮음 (자동) | 높음 (명시적) | 높음 (명시적) | 중간 | 중간 |
| **필요 없을 때 스킵** | ❌ 불가 | ✅ 가능 | ✅ 가능 | ✅ (LAZY 유지) | ✅ (LAZY 유지) |
| **페이징** | ❌ | ❌ | ❌ | ✅ | ✅ |

**EAGER는 4가지 해결책의 대안이 아닙니다.** N+1을 "개발자 눈에 보이지 않게 숨길 뿐"이며, 동시에 필요 없는 곳에서도 항상 로딩되는 과잉 페치 문제를 추가로 만들어냅니다.

4가지 해결책이 EAGER와 근본적으로 다른 이유는, **"어떤 데이터를, 어떤 쿼리에서, 어떤 방식으로 가져올지"를 개발자가 명시적으로 제어**할 수 있다는 점입니다.

---

## 6. 해결책 1: JOIN FETCH

### 개념

JPQL에서 `JOIN FETCH` 키워드를 사용해 연관 엔티티를 **SQL JOIN으로 한 번에** 가져옵니다.

> *"Use an outer join to load all instances of the related entity or collection at once, as part of the execution of a query."*
>
> — Hibernate, [`FetchMode.JOIN` Javadoc](https://docs.hibernate.org/orm/6.4/javadocs/org/hibernate/annotations/FetchMode.html)

### 구현

엔티티는 기본 LAZY 설정과 동일합니다. Repository에 JPQL을 추가합니다.

```java
// JoinFetchTeamRepository.java
public interface JoinFetchTeamRepository extends JpaRepository<Team, Long> {

    @Query("SELECT DISTINCT t FROM JfTeam t JOIN FETCH t.members")
    List<Team> findAllWithMembers();
}
```

`DISTINCT`가 필요한 이유: `JOIN`은 카테시안 곱(cartesian product)을 만들어 팀 1개에 멤버가 3명이면 같은 팀 행이 3개 반환됩니다. `DISTINCT`로 중복을 제거합니다.

### 실제 실행 SQL

```sql
-- 1번: JOIN으로 Team + Member 한 번에 조회
SELECT DISTINCT t1_0.id, t1_0.name,
                m1_0.team_id, m1_0.id, m1_0.name
FROM jf_team t1_0
INNER JOIN jf_member m1_0 ON t1_0.id = m1_0.team_id

-- 합계: 1번
```

### 테스트

```java
@Test
void join_fetch로_N_plus_one_해결() {
    List<Team> teams = teamRepository.findAllWithMembers(); // 1번 쿼리 (JOIN)

    teams.stream()
         .flatMap(team -> team.getMembers().stream()); // 추가 쿼리 없음

    assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
}
```

### 장단점

| | 내용 |
|---|---|
| **장점** | 단 1번의 쿼리로 모든 데이터 로딩 |
| **장점** | 구현이 단순하고 직관적 |
| **단점** | **페이징과 함께 사용 불가** — Hibernate가 DB에서 페이징하지 못하고 전체 결과를 메모리로 올린 뒤 처리 (HHH90003004 경고 발생) |
| **단점** | INNER JOIN이므로 members가 없는 Team은 결과에서 제외됨 |
| **단점** | 쿼리마다 별도 JPQL 작성 필요 |

> *"Pagination over collection fetch is not recommended. HQL 'DISTINCT' was applied to the entity result to deduplicate results. Pagination is performed over all matching entities."*
>
> — Hibernate, HHH90003004 경고 메시지

---

## 7. 해결책 2: @EntityGraph

### 개념

`@EntityGraph`는 JPA 표준 스펙으로, Repository 메서드에 어노테이션을 선언하여 특정 연관관계를 **EAGER로 오버라이드**합니다. 내부적으로 **LEFT OUTER JOIN**을 사용합니다.

EntityGraph는 쿼리에 종속되지 않는 **재사용 가능한 페치 계획(load plan)** 입니다.

> *"An entity graph is the root of a 'load plan'. You can use a subgraph to control the fetching of sub-attributes via AttributeNode. The JPA-defined hint jakarta.persistence.fetchgraph retrieves only the attributes defined in the entity graph, while jakarta.persistence.loadgraph retrieves the entity graph attributes plus any attributes statically configured as EAGER."*
>
> — Hibernate, [EntityGraph Javadoc](https://docs.hibernate.org/orm/7.1/javadocs/org/hibernate/graph/EntityGraphs.html)

### 구현

엔티티는 기본 LAZY 설정과 동일합니다. Repository 메서드에 `@EntityGraph`를 선언합니다.

```java
// EntityGraphTeamRepository.java
public interface EntityGraphTeamRepository extends JpaRepository<Team, Long> {

    @EntityGraph(attributePaths = {"members"})
    List<Team> findAll(); // findAll()을 오버라이드하여 members를 EAGER 로딩
}
```

### 실제 실행 SQL

```sql
-- 1번: LEFT OUTER JOIN으로 Team + Member 한 번에 조회
SELECT DISTINCT t1_0.id, t1_0.name,
                m1_0.team_id, m1_0.id, m1_0.name
FROM eg_team t1_0
LEFT OUTER JOIN eg_member m1_0 ON t1_0.id = m1_0.team_id

-- 합계: 1번
```

### JOIN FETCH vs @EntityGraph 비교

| | JOIN FETCH | @EntityGraph |
|---|---|---|
| **JOIN 방식** | INNER JOIN | LEFT OUTER JOIN |
| **members 없는 팀** | 결과에서 제외 | 결과에 포함 |
| **JPQL 작성** | 필요 | 불필요 |
| **재사용성** | 쿼리마다 별도 작성 | 메서드 오버라이드로 재사용 |
| **페이징** | 메모리 페이징 경고 | 동일하게 경고 발생 |

### 테스트

```java
@Test
void entity_graph로_N_plus_one_해결() {
    List<Team> teams = teamRepository.findAll(); // @EntityGraph 적용 → 1번 쿼리

    teams.stream()
         .flatMap(team -> team.getMembers().stream()); // 추가 쿼리 없음

    assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
}
```

### 장단점

| | 내용 |
|---|---|
| **장점** | JPQL 없이 어노테이션만으로 페치 전략 오버라이드 |
| **장점** | LEFT OUTER JOIN으로 members가 없는 Team도 포함 |
| **장점** | 여러 메서드에 동일한 그래프 재사용 가능 |
| **단점** | JOIN FETCH와 마찬가지로 **페이징과 함께 사용 시 메모리 페이징 경고** |
| **단점** | 복잡한 중첩 연관관계에서 설정이 복잡해질 수 있음 |

---

## 8. 해결책 3: @BatchSize

### 개념

`@BatchSize`는 LAZY 로딩을 유지하면서, 컬렉션에 첫 접근이 발생하는 시점에 **IN 절**을 사용해 지정한 크기만큼 한 번에 로딩하는 방식입니다.

> *"Specifies a 'batch size' for batch fetching of collections or lazy entities. For example, @BatchSize(size=25) on a collection association of an Author entity means that when the collection is accessed for one Author, Hibernate will load the collections for up to 25 other Authors in the same persistence context."*
>
> — Hibernate, [`@BatchSize` Javadoc](https://docs.hibernate.org/orm/6.4/javadocs/org/hibernate/annotations/BatchSize.html)

JOIN을 사용하지 않고, 쿼리를 **N → ceil(N/size)** 로 줄입니다.

> *"The number of queries is reduced from N+1 to N/M+1, where M is the batch size."*
>
> — Hibernate User Guide, Fetching chapter

### 구현

Repository는 수정하지 않습니다. **엔티티의 컬렉션 필드**에 `@BatchSize`를 선언합니다.

```java
// batchsize/Team.java
@BatchSize(size = 10)                          // ← 이것만 추가
@OneToMany(mappedBy = "team", fetch = FetchType.LAZY)
private List<Member> members = new ArrayList<>();
```

```java
// BatchSizeTeamRepository.java
public interface BatchSizeTeamRepository extends JpaRepository<Team, Long> {
    // 일반 findAll() 그대로 사용 — Repository 수정 불필요
}
```

### 실제 실행 SQL

```sql
-- 1번: 팀 전체 조회 (일반 SELECT)
SELECT t1_0.id, t1_0.name FROM bs_team t1_0

-- 2번: 첫 번째 team.getMembers() 접근 시 → 배치로 한 번에 로딩
--   BatchSize(10) ≥ 팀 수(3)이므로 IN 절에 전부 포함
SELECT m1_0.team_id, m1_0.id, m1_0.name
FROM bs_member m1_0 WHERE m1_0.team_id IN (1, 2, 3)

-- 합계: 2번 (팀 조회 1 + 배치 로딩 1)
```

팀이 25개이고 BatchSize=10이라면:

```sql
-- 1번: SELECT * FROM bs_team
-- 2번: SELECT * FROM bs_member WHERE team_id IN (?,?,?,?,?,?,?,?,?,?)  ← 10개
-- 3번: SELECT * FROM bs_member WHERE team_id IN (?,?,?,?,?,?,?,?,?,?)  ← 10개
-- 4번: SELECT * FROM bs_member WHERE team_id IN (?,?,?,?,?)            ← 5개
-- 합계: 1 + ceil(25/10) = 4번
```

### 테스트

```java
@Test
void batch_size로_N_plus_one_해결() {
    List<Team> teams = teamRepository.findAll();           // 1번 쿼리
    assertThat(stats.getPrepareStatementCount()).isEqualTo(1);

    teams.stream()
         .flatMap(team -> team.getMembers().stream());     // IN 절 배치 로딩 → 1번 추가

    assertThat(stats.getPrepareStatementCount()).isEqualTo(2); // 총 2번
}
```

### 장단점

| | 내용 |
|---|---|
| **장점** | **페이징(Pageable)과 함께 사용 가능** — JOIN 하지 않으므로 카테시안 곱 없음 |
| **장점** | Repository 수정 불필요 (엔티티에만 선언) |
| **장점** | 카테시안 곱 문제 없음 |
| **단점** | 완전한 1번이 아닌 **1 + ceil(N/size)번** 실행 |
| **단점** | 데이터 수가 BatchSize를 초과하면 여전히 여러 쿼리 발생 |
| **단점** | DB의 IN 절 파라미터 수 제한에 영향받을 수 있음 |

---

## 9. 해결책 4: @Fetch(FetchMode.SUBSELECT)

### 개념

`@Fetch(FetchMode.SUBSELECT)`는 컬렉션에 처음 접근하는 시점에, **원래 실행한 SELECT 쿼리를 서브쿼리로 감싸서** 관련된 모든 컬렉션을 한 번에 로딩합니다.

> *"Use a secondary select with a subselect that re-executes an initial query to load all instances of the related entity or collection at once."*
>
> — Hibernate, [`FetchMode.SUBSELECT` Javadoc](https://docs.hibernate.org/orm/6.4/javadocs/org/hibernate/annotations/FetchMode.html)

`@BatchSize`가 부모 ID를 `IN (?, ?, ?)` 으로 열거하는 것과 달리, SUBSELECT는 **원본 쿼리 자체를 서브쿼리로 재사용**합니다.

> *"In batch fetching, the primary keys are determined via an 'IN' condition. In subselect fetching, the primary keys are determined by re-execution of the initial query within a SQL subselect."*
>
> — Hibernate User Guide, [Fetching chapter](https://docs.jboss.org/hibernate/orm/6.6/userguide/html_single/Hibernate_User_Guide.html)

### 구현

Repository는 수정하지 않습니다. **엔티티의 컬렉션 필드**에 `@Fetch(FetchMode.SUBSELECT)`를 선언합니다.

```java
// subselect/Team.java
@Fetch(FetchMode.SUBSELECT)                    // ← 이것만 추가
@OneToMany(mappedBy = "team", fetch = FetchType.LAZY)
private List<Member> members = new ArrayList<>();
```

```java
// SubselectTeamRepository.java
public interface SubselectTeamRepository extends JpaRepository<Team, Long> {
    // 일반 findAll() 그대로 사용 — Repository 수정 불필요
}
```

### 실제 실행 SQL

```sql
-- 1번: 팀 전체 조회
SELECT t1_0.id, t1_0.name FROM ss_team t1_0

-- 2번: 첫 번째 team.getMembers() 접근 시 → 원본 쿼리를 서브쿼리로 재사용
SELECT m1_0.team_id, m1_0.id, m1_0.name
FROM ss_member m1_0
WHERE m1_0.team_id IN (
    SELECT t1_0.id FROM ss_team t1_0    -- ← 원본 SELECT가 서브쿼리로 삽입
)

-- 합계: 항상 2번 (데이터 수와 무관)
```

### @BatchSize vs @Fetch(SUBSELECT) 비교

| | @BatchSize | @Fetch(SUBSELECT) |
|---|---|---|
| **로딩 방식** | `IN (?, ?, ?)` — ID 직접 열거 | `IN (SELECT id FROM ...)` — 서브쿼리 |
| **쿼리 횟수** | 1 + ceil(N/size) | 항상 1 + 1 = **2번** |
| **페이징** | 가능 | 가능 |
| **원본 쿼리 조건 반영** | ❌ ID만 전달 | ✅ 원본 WHERE 조건도 서브쿼리에 포함 |
| **데이터 양에 따른 성능** | BatchSize 초과 시 쿼리 증가 | 항상 2번으로 고정 |

### 테스트

```java
@Test
void subselect로_N_plus_one_해결() {
    List<Team> teams = teamRepository.findAll();           // 1번 쿼리
    assertThat(stats.getPrepareStatementCount()).isEqualTo(1);

    teams.stream()
         .flatMap(team -> team.getMembers().stream());     // 서브쿼리 로딩 → 1번 추가

    assertThat(stats.getPrepareStatementCount()).isEqualTo(2); // 총 2번
}
```

### 장단점

| | 내용 |
|---|---|
| **장점** | 데이터 수와 관계없이 **항상 2번 쿼리** (N의 크기에 영향받지 않음) |
| **장점** | Repository 수정 불필요 |
| **장점** | 페이징 가능 |
| **장점** | 원본 쿼리의 WHERE 조건이 서브쿼리에 그대로 반영됨 |
| **단점** | 현재 **컬렉션(OneToMany, ManyToMany)에만 적용 가능** — 단일 연관(ManyToOne)에는 사용 불가 |
| **단점** | 서브쿼리 방식은 일부 DB에서 최적화가 어려울 수 있음 |

> *"If you have an entity of which you know that there aren't that many of them, and almost all of them are in the session, then SUBSELECT should be a good choice."*
>
> — Hibernate, Fetching documentation

---

## 10. 4가지 해결책 비교 요약

### 쿼리 횟수 비교 (팀 3개, 각 팀 멤버 3명)

| 방법 | 쿼리 횟수 | 실행 시점 |
|---|---|---|
| EAGER (`@OneToMany`) | **4번** (1 + N) | 엔티티 로딩 즉시 (자동) |
| 문제 (LAZY 기본값) | **4번** (1 + N) | 컬렉션 접근 시마다 |
| JOIN FETCH | **1번** | 팀 조회 시 |
| @EntityGraph | **1번** | 팀 조회 시 |
| @BatchSize(size=10) | **2번** (1 + 1) | 첫 컬렉션 접근 시 배치 |
| @Fetch(SUBSELECT) | **2번** (1 + 1) | 첫 컬렉션 접근 시 서브쿼리 |

### 특성 비교

| | EAGER | JOIN FETCH | @EntityGraph | @BatchSize | SUBSELECT |
|---|:---:|:---:|:---:|:---:|:---:|
| N+1 해결 | ❌ | ✅ | ✅ | ✅ | ✅ |
| 쿼리 횟수 | 1 + N | 1 | 1 | 1 + ceil(N/size) | 2 |
| JOIN 방식 | 별도 SELECT | INNER JOIN | LEFT OUTER JOIN | IN 절 | 서브쿼리 |
| 페이징 가능 | ❌ | ❌ | ❌ | ✅ | ✅ |
| Repository 수정 | 불필요 | 필요 | 필요 | 불필요 | 불필요 |
| 엔티티 수정 | 필요 | 불필요 | 불필요 | 필요 | 필요 |
| 쿼리 제어 가능 | ❌ 전역 강제 | ✅ 쿼리별 | ✅ 쿼리별 | ✅ LAZY 유지 | ✅ LAZY 유지 |
| members 없는 팀 포함 | ✅ | ❌ | ✅ | ✅ | ✅ |

### 상황별 권장 전략

| 상황 | 권장 방법 |
|---|---|
| 단순 조회, 페이징 없음 | **JOIN FETCH** 또는 **@EntityGraph** |
| 페이징이 필요한 경우 | **@BatchSize** |
| 데이터 양이 가변적이고 항상 2번 쿼리를 보장해야 할 때 | **@Fetch(SUBSELECT)** |
| JPQL 없이 선언적으로 관리하고 싶을 때 | **@EntityGraph** |
| 쿼리를 최소화하고 싶지만 JOIN의 카테시안 곱을 피하고 싶을 때 | **@BatchSize** |
| **절대 권장하지 않는 경우** | EAGER를 N+1 해결책으로 사용 |

---

## 참고 문서

- [Hibernate ORM 6.6 User Guide — Fetching](https://docs.jboss.org/hibernate/orm/6.6/userguide/html_single/Hibernate_User_Guide.html)
- [Hibernate `@BatchSize` Javadoc](https://docs.hibernate.org/orm/6.4/javadocs/org/hibernate/annotations/BatchSize.html)
- [Hibernate `FetchMode` Javadoc](https://docs.hibernate.org/orm/6.4/javadocs/org/hibernate/annotations/FetchMode.html)
- [Hibernate `EntityGraph` Javadoc](https://docs.hibernate.org/orm/7.1/javadocs/org/hibernate/graph/EntityGraphs.html)