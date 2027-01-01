<p align="center">
  <img src="assets/logo.svg" width="160" alt="devhaul 로고: 등껍질에 터미널 기호가 있는 거북이">
</p>

<h1 align="center">devhaul</h1>

<p align="center">
  <b>개발 환경을 어떤 컴퓨터로든 옮긴다.</b><br>
  <code>git clone</code> 으로 돌아오지 않는 것을 찾아, 암호화해 옮기고, 실제로 돌아가는지 확인한다.
</p>

<p align="center">
  <a href="https://github.com/nekory-dev/devhaul/actions/workflows/ci.yml"><img src="https://github.com/nekory-dev/devhaul/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI"></a>
  <a href="https://github.com/nekory-dev/devhaul/releases/latest"><img src="https://img.shields.io/github/v/release/nekory-dev/devhaul?color=129D92" alt="최신 릴리즈"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-129D92" alt="라이선스: Apache 2.0"></a>
  <img src="https://img.shields.io/badge/platform-Windows%20%7C%20Linux%20%7C%20macOS-129D92" alt="지원: Windows, Linux, macOS">
  <img src="https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.5">
  <img src="https://img.shields.io/badge/status-early%20development-orange" alt="상태: 개발 초기">
</p>

<p align="center">
  <a href="#빠른-시작">빠른 시작</a> ·
  <a href="#명령어">명령어</a> ·
  <a href="#설치">설치</a> ·
  <a href="docs/GUIDE.ko.md">사용 설명서</a> ·
  <a href="#동작-방식">동작 방식</a> ·
  <a href="#로드맵">로드맵</a> ·
  <a href="CONTRIBUTING.md">기여</a> ·
  <a href="README.md">English</a>
</p>

<p align="center">
  <img src="assets/check.svg" width="880" alt="devhaul check 의 출력: 커밋하지 않은 변경, stash, 푸시하지 않은 커밋, Git 에 없는 프로젝트 등 이 컴퓨터에만 있는 것 9건">
</p>

## 왜 필요한가

컴퓨터를 반납하거나 초기화하거나 바꾸려고 한다. 코드는 GitHub 에 있으니 괜찮아 보인다. 하지만 푸시하지 않은 브랜치, 잊고 있던 stash, Git 에 올린 적 없는 프로젝트, 일부러 Git 에서 뺀 `.env`, Docker 볼륨 안의 DB 는 돌아오지 않는다.

백업 도구는 시킨 것만 복사한다. devhaul 은 **잊고 있던 것**을 알려 주고, 옮기고, 새 컴퓨터에서 프로젝트를 빌드해 이사가 끝났는지 보여 준다.

> [!IMPORTANT]
> 아직 개발 초기이다. 옛 컴퓨터를 지우기 전에 새 컴퓨터에서 `devhaul verify` 를 실행한다.

## 주요 기능

| 단계 | 하는 일 |
|---|---|
| **진단**<br>`check` | 푸시하지 않은 커밋, 커밋하지 않은 변경, stash, 원격 없는 저장소, Git 에 없는 프로젝트, 비밀 파일, 다시 만들 수 없을지 모르는 무시된 파일, Docker 의 DB 와 볼륨 |
| **묶기**<br>`pack` `unpack` | 목록에서 프로젝트를 골라, USB 나 클라우드로 옮길 암호화한 파일 하나로 만든다. 파일마다 SHA-256 으로 확인한다. 비밀 파일은 고른 것만 넣는다 |
| **보내기**<br>`send` `receive` | 같은 네트워크의 컴퓨터로 일회용 코드를 써서 바로 보낸다. 계정도 서버도 없다 |
| **준비**<br>`tools` | 프로젝트가 요구하는 JDK 와 Node.js 를 읽고, 없는 것을 확인받은 뒤 `winget`, Homebrew, `apt` 로 설치한다 |
| **확인**<br>`verify` | 새 컴퓨터에서 빌드, 시험, 앱 기동을 해 보고, 실패하면 무엇이 없는지 알린다. [로컬 AI](docs/GUIDE.ko.md#로컬-ai-에게-오류-설명-듣기) 를 켜 두었으면 나머지 오류를 설명하게 할 수 있다 |

Windows, Linux, macOS 사이를 옮길 때 Git 설정, 줄바꿈, 실행 권한, 파일 이름을 맞춘다. 화면은 한국어와 영어를 지원하고, `check` 는 다른 프로그램이 읽을 JSON 도 낸다.

## 빠른 시작

**옛 컴퓨터**에서 잃을 것을 확인하고 보낸다.

```bash
devhaul check ~/projects
devhaul send ~/projects        # 주소와 일회용 코드를 보여 준다
```

**새 컴퓨터**에서 받고, 돌아가는지 확인한다.

```bash
devhaul receive 192.168.0.12   # 코드와 폴더를 묻고, 없는 도구를 설치할지 묻는다
devhaul verify ~/projects
```

같은 네트워크가 아니거나 옛 컴퓨터를 먼저 보내야 하면 파일로 옮긴다.

```bash
devhaul pack ~/projects                       # 옛 컴퓨터: 무엇을 묶고 어디에 저장할지 묻는다
devhaul unpack devhaul-2026-01-02-0304.haul   # 새 컴퓨터: 어디에 복원할지 묻는다
```

<p align="center">
  <img src="assets/pack.svg" width="880" alt="devhaul pack 이 보여 주는 목록: 프로젝트 6개 중 5개와 .env 파일 1개를 골랐다">
</p>

오래된 프로젝트가 있으면 `pack` 과 `send` 는 두고 가도 될 것을 먼저 추천하고, 이 컴퓨터에만 있는 것을 알려 준다. 그다음 이런 목록을 보여 준다. 화살표로 움직이고 스페이스로 고른다. 한국어 컴퓨터에서는 한국어로 나온다. `.env` 와 키는 거기서 고르거나 `--with-secrets` 나 `--secret` 을 붙여야 함께 간다. 명령마다 자세한 설명은 [사용 설명서](docs/GUIDE.ko.md)에 있다.

## 명령어

| 어디서 | 명령 | 하는 일 | 옵션 |
|---|---|---|---|
| 어디서나 | `devhaul` | 설치되어 있는지와 다음에 할 일을 보여 준다 | `--version` 은 설치된 버전, `--help` 는 모든 명령 |
| 옛 컴퓨터 | `devhaul check [폴더]` | 잃을 것을 찾는다. 읽기만 한다 | `--all`, `--json`, `--redact` |
| | `devhaul pack [폴더]` | 암호화한 파일 하나로 묶는다 | `--to`, `--preview`, `--secret`, `--with-secrets`, `--yes` |
| | `devhaul send [폴더]` | 같은 네트워크의 컴퓨터로 보낸다 | `--secret`, `--with-secrets`, `--yes` |
| 새 컴퓨터 | `devhaul unpack <파일>` | 묶음을 확인하고 복원한다 | `--to`, `--preview`, `--yes` |
| | `devhaul receive <주소>` | `send` 가 보내는 것을 받아 복원한다 | `--to`, `--yes` |
| | `devhaul tools [폴더]` | 필요한 JDK 와 Node.js 를 보여 준다 | `--install`, `--yes` |
| | `devhaul verify [폴더]` | 빌드, 시험, 앱 기동을 해 본다 | `--yes`, `--start` |
| 어디서나 | `devhaul update` | devhaul 을 최신 버전으로 바꾼다. 먼저 묻는다 | `--yes` |

폴더를 생략하면 현재 폴더이다. 옵션 설명은 `devhaul <명령> --help` 로 본다.

## 설치

**Windows** (PowerShell)

```powershell
irm https://raw.githubusercontent.com/nekory-dev/devhaul/main/install.ps1 | iex
```

**Linux, macOS**

```bash
curl -fsSL https://raw.githubusercontent.com/nekory-dev/devhaul/main/install.sh | sh
```

업데이트할 때는 `devhaul update` 나 같은 줄을 다시 실행한다. [최신 릴리즈](https://github.com/nekory-dev/devhaul/releases/latest)를 내려받아 해시를 확인하고, 관리자 권한 없이 내 계정에만 설치하고, `PATH` 에 넣는다. 먼저 [install.ps1](install.ps1) 과 [install.sh](install.sh) 를 읽어 봐도 된다. Java 가 들어 있어 Git 만 있으면 된다.

그다음 `devhaul` 을 치면 설치되어 있는지, `devhaul --version` 을 치면 어떤 버전인지 나온다.

<details>
<summary>스크립트 없이 설치하기</summary>

[최신 릴리즈](https://github.com/nekory-dev/devhaul/releases/latest)에서 운영체제에 맞는 파일을 내려받는다. 해시는 `SHA256SUMS` 에 있다. `devhaul` 만 입력해 쓰려면 프로그램이 있는 폴더를 `PATH` 에 넣는다.

| 운영체제 | 실행 | 참고 |
|---|---|---|
| Windows x64 | 압축을 풀고 터미널에서 `devhaul\devhaul.exe` | 서명이 없어 처음에 Windows 가 경고할 수 있다 |
| Linux x64 | `tar xzf devhaul-*.tar.gz` 뒤 `devhaul/bin/devhaul` | 언어 설정이 UTF-8 이 아니면 `export LC_ALL=C.UTF-8` 을 먼저 실행한다 |
| macOS (Apple 실리콘) | `tar xzf devhaul-*.tar.gz` 뒤 터미널에서 `devhaul.app/Contents/MacOS/devhaul` | Apple 의 서명이 없다. 내려받은 파일을 macOS 가 막으면 `xattr -dr com.apple.quarantine devhaul.app` 을 먼저 실행한다 |

</details>

<details>
<summary>지우기</summary>

- **Windows:** `%LOCALAPPDATA%\Programs\devhaul` 폴더를 지우고, "계정의 환경 변수 편집" 의 `Path` 에서 뺀다.
- **Linux, macOS:** `rm -r ~/.local/share/devhaul ~/.local/bin/devhaul`. 설치 스크립트가 셸 설정에 `# devhaul` 줄을 넣었으면 함께 지운다.

</details>

<details>
<summary>직접 빌드하기</summary>

JDK 25 와 Git 이 필요하다.

```bash
git clone https://github.com/nekory-dev/devhaul.git
cd devhaul
./gradlew :cli:packageApp      # Windows 에서는 .\gradlew :cli:packageApp
```

압축 파일은 `cli/build/package/` 에 생긴다. 빌드한 운영체제용만 만든다.

</details>

<details>
<summary>시험한 범위</summary>

| 운영체제 | 방법 |
|---|---|
| Windows | Windows 11 실제 컴퓨터, 그리고 바꿀 때마다 GitHub Actions |
| Ubuntu 24.04 | 컨테이너, 그리고 바꿀 때마다 GitHub Actions. 실제 컴퓨터에서는 아직 |
| macOS 15, Apple 실리콘 | 바꿀 때마다 GitHub Actions. 실제 Mac 에서는 아직 |
| Intel Mac | 지원하지 않음 |

보내기는 Windows 와 Linux 컨테이너 사이에서 시험했고, 실제 컴퓨터 두 대 사이에서는 아직 해 보지 않았다. 써 보았다면 [알려 주기](https://github.com/nekory-dev/devhaul/issues/new/choose) 바란다.

</details>

## 동작 방식

```mermaid
flowchart LR
    subgraph old["옛 컴퓨터"]
        direction TB
        check["<b>check</b><br>여기에만 있는 것 찾기"] --> pack["<b>pack</b> 또는 <b>send</b><br>암호화하고 다시 읽어 비교"]
    end
    subgraph new["새 컴퓨터"]
        direction TB
        unpack["<b>unpack</b> 또는 <b>receive</b><br>전부 확인한 뒤 복원"] --> tools["<b>tools</b><br>없는 도구 설치"] --> verify["<b>verify</b><br>빌드, 시험, 기동"]
    end
    old -- "암호화한 묶음 하나:<br>USB, 클라우드, 네트워크" --> new
```

묶음은 [age](https://age-encryption.org) 로 암호화한 zip 이다. devhaul 이 없어도 `age -d -o bundle.zip devhaul-*.haul` 로 열 수 있다.

### 안전 원칙

| 원칙 | 뜻 |
|---|---|
| **진단은 읽기만 한다** | `check` 는 파일과 컨테이너를 바꾸지 않는다 |
| **덮어쓰지 않는다** | 새 컴퓨터에 이미 있는 프로젝트는 통째로 건너뛴다 |
| **전부 아니면 전무** | 묶음이 조금이라도 손상됐거나 비밀번호가 틀리면 아무것도 쓰지 않는다 |
| **비밀은 직접 고른다** | 이름으로만 찾고, 고른 것만 연다. 값은 보여 주지 않는다 |
| **시키지 않으면 내보내지 않는다** | 계정, 서버, 사용 기록 수집이 없다. `send` 만 암호화한 묶음을 네트워크에 내놓고, 코드는 네트워크로 보내지 않는다. 새 버전은 `update` 를 실행할 때만 확인한다 |
| **먼저 묻는다** | 도구 설치, 프로젝트 코드 실행, 앱 기동을 따로 묻는다 |

보안 문제를 찾으면 [비공개로](SECURITY.md) 알려 주기 바란다.

## 기술 스택

| 영역 | 선택 | 이유 |
|---|---|---|
| 언어 | Kotlin 2.5, JDK 25 | 코드 하나로 세 운영체제를 지원한다. 경고는 오류로 다룬다 |
| 명령줄 | [Clikt](https://github.com/ajalt/clikt) 5 | 옵션, 도움말, 오류를 맡는 작은 라이브러리 |
| 암호화 | age 형식, [kage](https://github.com/android-password-store/kage) | 암호 방식을 직접 만들지 않고, 여러 구현이 있는 공개 형식을 쓴다 |
| 데이터 | kotlinx.serialization | 묶음의 파일 목록과 JSON 출력 |
| Git | 설치된 `git` | 터미널에서 쓰는 것과 같은 설정으로 같은 답을 얻는다 |
| 시험 | JUnit 6, 실제 `git` 저장소 | 바꿀 때마다 Windows, Ubuntu, macOS 에서 돌린다 |
| 빌드 | Gradle 9.8 | 설정 캐시로 다시 빌드하는 시간을 줄인다 |
| 배포 | `jpackage` | 필요한 부분만 담은 Java 를 함께 넣어 사용자가 Java 를 설치하지 않아도 된다 |
| 자동화 | GitHub Actions | 빌드, 시험, 만든 프로그램 실행, 세 운영체제의 릴리즈 초안 |

### 구조

```mermaid
flowchart TB
    subgraph cli["cli"]
        direction LR
        commands["명령"] --- messages["문장<br>영어, 한국어"] --- json["JSON, 이름 가리기"]
    end
    subgraph core["core"]
        direction LR
        c1["check"] ~~~ c2["pack"] ~~~ c3["transfer"] ~~~ c4["tools"] ~~~ c5["verify"]
    end
    subgraph system["컴퓨터에 설치된 프로그램"]
        direction LR
        s1["git"] ~~~ s2["docker"] ~~~ s3["winget, brew, apt"] ~~~ s4["gradlew, mvnw"]
    end
    cli --> core --> system
```

`core` 는 찾은 것을 데이터로 돌려주고, 명령줄과 언어를 모른다. `cli` 가 문장이나 JSON 으로 바꾼다. 그래서 로직을 시험하기 쉽고, 나중에 데스크톱 화면을 붙일 수 있다.

```text
devhaul/
├── core/    진단, 묶음, 전송, 도구, 확인
├── cli/     명령, 언어별 문장, JSON
└── docs/    사용 설명서, 계획서, 릴리즈하는 법
```

## 로드맵

- [x] Git, 프로젝트, 비밀 파일, Docker 진단
- [x] Windows, Linux, macOS 사이를 옮기는 암호화 묶음
- [x] 없는 JDK 와 Node.js 찾기와 설치
- [x] 새 컴퓨터에서 빌드, 시험, 기동 확인
- [x] 같은 네트워크로 보내기
- [x] 세 운영체제용 첫 릴리즈
- [ ] 한 줄로 설치 (`winget`, Homebrew)
- [ ] 로컬 DB 옮기기. Docker 의 MySQL 부터
- [ ] 다른 컴퓨터를 스스로 찾는 데스크톱 앱

자세한 계획은 [계획서](docs/PROJECT_PLAN.md)에 있다. devhaul 이 놓친 것을 [알려 주면](https://github.com/nekory-dev/devhaul/issues/new/choose) 다음에 할 일을 정하는 데 도움이 된다.

## 다른 도구가 나은 경우

- 여러 컴퓨터의 **dotfile** 관리: [chezmoi](https://github.com/twpayne/chezmoi)
- 전체를 **주기적으로 백업**: [restic](https://github.com/restic/restic), [Kopia](https://github.com/kopia/kopia)
- **설치한 프로그램, 에디터, 셸 설정**: [Repot](https://github.com/junjuny0227/Repot)

devhaul 은 이런 도구와 함께 쓸 수 있다. 프로젝트와 그것을 돌리는 데 필요한 것만 다룬다.

## 기여

버그 신고, 진단이 놓친 것, PR 을 한국어와 영어로 받는다. [CONTRIBUTING.md](CONTRIBUTING.md) 부터 보면 된다.

## 라이선스

Copyright 2026 nekory-dev. [Apache License 2.0](LICENSE) 을 따른다. 배포본에는 [다른 사람들이 만든 소프트웨어](THIRD-PARTY.md)도 들어 있다.
