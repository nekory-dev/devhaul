<p align="center">
  <img src="assets/logo.svg" width="180" alt="devhaul 로고: 등껍질에 터미널 기호가 있는 거북이">
</p>

<h1 align="center">devhaul</h1>

<p align="center"><b>Move your dev environment to any machine.</b></p>

<p align="center"><a href="README.md">English</a> | 한국어</p>

`git clone` 과 패키지 설치만으로는 돌아오지 않는 것들을 찾아, 안전하게 옮기고, 새 컴퓨터에서 실제로 돌아가는지 확인하는 도구.

상태: **개발 초기 (2026-12-30).** `check` 로 Git 저장소, Git 에 없는 프로젝트, 비밀 파일, Docker 의 DB 와 볼륨을 진단하고, `pack` 으로 암호화한 파일 하나로 묶고, `unpack` 으로 복원한다. `send` 와 `receive` 는 같은 네트워크의 컴퓨터로 바로 보낸다. `tools` 는 필요한 도구 중 없는 것을 알리고 설치하고, `verify` 는 옮긴 프로젝트가 돌아가는지 확인한다. DB 옮기기는 아직 없다. **옛 컴퓨터를 지우기 전에 새 컴퓨터에서 `verify` 를 실행해 본다.**

- 계획서: [docs/PROJECT_PLAN.md](docs/PROJECT_PLAN.md)

## 설치

Java 는 필요 없다. Git 은 설치되어 있어야 한다. 아직 공개한 배포본이 없어서 직접 만들어야 한다 (아래 개발).

- Windows x64: `devhaul-<버전>-windows-x64.zip` 을 풀고 `devhaul\devhaul.exe` 를 터미널에서 실행한다. 서명하지 않아서 처음 실행할 때 Windows 가 경고할 수 있다.
- Linux x64: `tar xzf devhaul-<버전>-linux-x64.tar.gz` 로 풀고 `devhaul/bin/devhaul` 을 실행한다. 언어 설정이 UTF-8 이 아니면 `export LC_ALL=C.UTF-8` 을 먼저 실행한다.
- macOS (Apple 실리콘): `tar xzf devhaul-<버전>-macos-arm64.tar.gz` 로 풀고 터미널에서 `devhaul.app/Contents/MacOS/devhaul` 을 실행한다. Apple 의 서명이 없어서 내려받은 파일을 macOS 가 막으면 `xattr -dr com.apple.quarantine devhaul.app` 을 먼저 실행한다.

## 사용

```bash
devhaul check ~/projects            # 폴더 아래의 Git 저장소와 프로젝트를 모두 조사. 생략하면 현재 폴더
devhaul check --json ~/projects     # 다른 프로그램이 읽는 JSON
devhaul check --redact ~/projects   # 이름을 가린 결과. --json 과 함께 쓸 수 있다
```

- 찾는 것: 원격 없음, 폴더뿐인 원격, 푸시하지 않은 커밋, 커밋하지 않은 변경, stash, Git 에 없는 비밀 파일, Git 저장소가 아닌 프로젝트
- 프로젝트는 빌드 파일(`build.gradle`, `pom.xml`, `package.json` 등), Compose 파일, `.env` 로 알아본다. 이런 파일이 없는 폴더와 숨김 폴더는 알리지 않는다.
- Git 이 무시하는 파일도 알린다. 개인 메모, 로컬 DB 파일, 도구 설정처럼 다시 만들 수 없는 것이 섞여 있기 때문이다. 이름으로 보아 다시 만들 수 있는 것(`build`, `dist`, `.idea`, `*.log` 등)은 뺀다.
- 비밀 파일(`.env`, `application-*.yml`, 키와 키 저장소)은 이름으로만 찾는다. 내용은 읽지 않는다. `node_modules`, `.gradle`, `build`, `target`, `venv` 안은 찾지 않는다.
- `check` 는 읽기만 한다. 네트워크를 쓰지 않는다. 원격과의 비교는 마지막 fetch 또는 push 기준이다.
- Docker 는 폴더와 관계없이 이 컴퓨터 전체의 DB 컨테이너와 볼륨을 알린다. 컨테이너를 켜거나 바꾸지 않고, 비밀번호가 들어 있는 환경 변수는 읽지 않는다. DB 는 이미지 이름으로 알아본다.
- 종료 코드: 진단을 마치면 잃는 것이 있어도 0, 조사하지 못한 곳이 있거나 저장소와 프로젝트를 하나도 찾지 못하면 1
- `--json` 은 화면의 언어와 관계없이 같은 값을 낸다. 한글 등은 `\uXXXX` 로 적어 어떤 인코딩에서도 깨지지 않는다. 필드를 없애거나 뜻을 바꾸면 `formatVersion` 을 올린다.
- 버그를 신고할 때는 `--redact` 를 쓴다. 폴더, 브랜치, 컨테이너, 볼륨 이름을 번호로 바꾸고 외부 프로그램의 오류 원문을 뺀다. 개수와 문제의 종류는 남으므로 올리기 전에 확인한다.
- 같은 문제가 세 곳 이상이면 한 번만 쓰고 이름을 모아 보여 준다. 건수는 묶기 전의 수이다. `--json` 은 묶지 않는다.
- 화면은 영어와 한국어를 지원한다. 운영체제가 한국어이면 한국어, 그 밖에는 영어로 나온다. 바꾸려면 환경 변수 `DEVHAUL_LANG` 에 `en` 또는 `ko` 를 넣는다.

### 묶기

```bash
devhaul pack ~/projects                                  # 미리보기. 아무것도 쓰지 않는다
devhaul pack ~/projects --to /media/usb                  # 비밀번호를 묻고 묶는다
devhaul pack ~/projects --to /media/usb --secret blog    # blog 의 .env 도 묶는다
```

- 저장소는 `.git`, 커밋하지 않은 변경, 무시하는 메모까지 묶는다. Git 에 없는 프로젝트도 묶는다.
- 비밀 파일은 고른 것만 묶는다. `--with-secrets` 는 `.env` 같은 설정을 확인받고 모두 고른다. 키는 `--secret` 에 파일을 하나씩 적는다. `.git/config` 의 토큰처럼 다른 파일 안에 적힌 비밀은 알아내지 못하고 함께 묶는다.
- 묶지 않는 것: 다시 만들 수 있는 것(`node_modules`, Git 이 무시하는 `build` 등), 프로젝트에 들어 있지 않은 파일, Docker 의 DB. 링크는 따라가지 않고 가리키는 곳만 적는다.
- 다 묶은 뒤 다시 읽어 파일마다 SHA-256 을 확인해야 완성된 이름을 준다. 묶는 동안 파일이 바뀌면 멈추고 아무것도 남기지 않는다.
- 묶음은 [age](https://age-encryption.org) 로 암호화한 zip 이다. devhaul 이 없어도 `age -d -o bundle.zip devhaul-*.haul` 로 열 수 있다. 비밀번호를 잊으면 아무도 열 수 없다.
- 터미널이 아니면 표준 입력의 첫 줄을 비밀번호로 읽는다. 비밀번호를 계산할 때 메모리를 잠깐 300MB 쯤 쓴다.

### 파일 옮기기

묶음은 암호화되어 있어 USB, 클라우드 폴더, [LocalSend](https://localsend.org) 같은 앱 등 어떤 방법으로 옮겨도 된다. 비밀번호는 다른 곳에 둔다. 두 컴퓨터가 같은 네트워크에 있으면 파일을 옮길 필요 없이 바로 보낼 수 있다.

### 네트워크로 보내기

```bash
devhaul send ~/projects        # 옛 컴퓨터: 묶은 뒤 주소와 코드를 보여 준다
devhaul receive 192.168.0.12   # 새 컴퓨터: 코드를 묻고, 전부 확인한 뒤 복원한다
```

- 코드가 곧 비밀번호이다. 매번 새로 만드는 단어 6개이고 네트워크로는 보내지 않는다. `send` 가 켜져 있는 동안 같은 네트워크의 누구나 암호화한 묶음을 받을 수 있지만 코드가 없으면 열 수 없다. 바뀌거나 가짜인 묶음은 거부한다.
- `send` 에도 `pack` 처럼 `--secret` 과 `--with-secrets` 를 쓴다. 새 컴퓨터가 복원을 마치거나 연결 없이 1시간이 지나면 끝난다. 끊기면 같은 코드로 `receive` 를 다시 실행한다.
- 같은 네트워크에서만 된다. 인터넷 너머로는 보낼 수 없고, 회사나 공용 네트워크는 컴퓨터끼리의 연결을 막기도 한다. Tailscale 같은 VPN 의 주소도 서로 접속되면 쓸 수 있다. Windows 가 방화벽을 물을 수 있다.
- 두 컴퓨터 모두 암호화한 임시 파일을 둘 용량이 필요하다. 끝나면 지운다.
- 실제 컴퓨터 두 대 사이에서는 아직 확인하지 않았다.

### 복원

```bash
devhaul unpack devhaul-2026-01-02-0304.haul                   # 묶음을 확인하고 내용을 보여 준다
devhaul unpack devhaul-2026-01-02-0304.haul --to ~/projects   # 계획을 보여 주고 확인받은 뒤 복원한다
```

- 묶음 전체를 먼저 확인한다. 하나라도 손상됐거나 비밀번호가 틀리면 아무것도 쓰지 않는다.
- 이미 있는 프로젝트는 통째로 건너뛴다. 덮어쓰거나 합치지 않는다.
- Windows 와 Linux 사이를 옮기면 운영체제에 따라 다른 Git 설정을 맞춘다. Linux 에서는 실행 권한을 주고, 고치지 않은 파일의 Windows 줄바꿈을 커밋된 줄바꿈으로 되돌린다. Git 이 설치되어 있어야 한다.
- Windows 에서 쓸 수 없는 이름, 대소문자만 다른 이름, 만들 수 없는 링크, 묶을 때 뺀 비밀 파일을 알린다.
- 쓰기 전에 묻는다. 터미널이 아니면 `--yes` 를 붙인다.

### 필요한 도구

`devhaul tools ~/projects` 는 프로젝트가 요구하는 JDK 와 Node.js 버전이 이 컴퓨터에 있는지 보여 준다. `unpack` 도 복원한 뒤에 보여 준다.

- `build.gradle(.kts)`, `pom.xml`, `package.json`, `.java-version`, `.sdkmanrc`, `.nvmrc`, `.node-version`, `.tool-versions` 를 실행하지 않고 읽는다. 변수로 적은 버전은 "적혀 있지 않음" 으로 나온다.
- `Gradle 이 받음` 은 Gradle 이 JDK 를 알아서 내려받게 설정한 프로젝트이다.
- `--install` 을 붙이지 않으면 아무것도 설치하지 않는다.

`devhaul tools --install ~/projects` 는 없는 버전을 Windows 는 `winget`, macOS 는 Homebrew, Ubuntu 와 Debian 은 `apt` 로 설치한다. 실행할 명령을 그대로 보여 주고 먼저 묻는다. `unpack` 도 복원한 뒤에 묻는다.

- 이미 있는 JDK 와 Node.js 를 지우거나 새 버전으로 바꾸지 않고, 기본 `java` 도 그대로 둔다. macOS 는 `JAVA_HOME` 이 없으면 가장 높은 버전을 쓰므로, 유지하려면 `JAVA_HOME` 을 정해 둔다.
- 다른 버전의 Node.js 가 이미 있으면 더 설치하지 않는다. nvm 이나 fnm 같은 버전 관리 도구를 쓴다.

### 돌아가는지 확인

`devhaul verify ~/projects` 는 프로젝트마다 빌드하고 시험하고, Spring Boot 앱을 켜서 준비되는지 본다.

- 프로젝트의 코드를 실행하므로 명령을 보여 주고 먼저 묻는다.
- 앱을 켜는 것은 따로 묻는다. **앱은 설정에 적힌 DB 에 연결하고, 마이그레이션 등으로 내용을 바꿀 수 있다.** 이 컴퓨터에서만 접속되는 임의의 포트로 켜고, 확인한 뒤 끈다.
- 실패한 까닭은 출력을 보고 짐작한 것이다. 출력에는 비밀 값이 섞일 수 있어 보여 주지 않고, 직접 실행할 명령을 알려 준다.
- Gradle 이나 Maven 래퍼가 있는 프로젝트만 확인한다. Node.js 프로젝트는 아직 하지 않는다.

## 개발

JDK 25 가 필요하다. Gradle 은 따로 설치하지 않는다. Windows 에서는 `./gradlew` 대신 `.\gradlew` 를 쓴다.

```bash
./gradlew build                      # 빌드와 전체 시험
./gradlew :cli:run --args="--help"   # 바로 실행
./gradlew :cli:installDist           # cli/build/install/devhaul/bin 에 실행 파일 생성
./gradlew :cli:packageApp           # cli/build/package 에 Java 를 포함한 압축 파일 생성. 실행 중인 운영체제용만 만든다
```

한국어 Windows 의 PowerShell 에서 `:cli:run` 의 한글이 깨지면 그 터미널에서 아래를 한 번 실행한다. `chcp 65001` 을 따로 실행하면 다음 명령 전에 원래대로 돌아가 효과가 없다. `installDist` 로 만든 실행 파일은 그대로 써도 된다.

```powershell
[Console]::OutputEncoding = [Text.Encoding]::UTF8
```

| 위치 | 내용 |
|---|---|
| `core/` | 조사, 계획, 포장, 복원 로직. 화면과 명령줄을 모른다 |
| `cli/` | 명령줄 화면 |
| `gradle/libs.versions.toml` | 라이브러리 버전 |
| `.github/workflows/ci.yml` | Windows 와 Ubuntu 자동 시험 |
| `.github/workflows/macos.yml` | macOS 시험. 이름에 `macos` 가 든 브랜치를 푸시하거나 직접 실행할 때만 |

| 운영체제 | 시험 |
|---|---|
| Windows 11 | 통과 (2026-12-29) |
| Ubuntu (컨테이너) | 통과 (2026-12-29) |
| macOS 15, Apple 실리콘 (GitHub Actions) | 통과 (2026-12-30) |

실제 Mac 과 실제 Ubuntu 컴퓨터에서는 아직 써 보지 않았다. Intel Mac 은 지원하지 않는다.

## 라이선스

Copyright 2026 nekory-dev. [Apache License 2.0](LICENSE) 을 따른다.

배포본에는 [다른 사람들이 만든 소프트웨어](THIRD-PARTY.md)도 들어 있다. 릴리즈하는 법은 [docs/RELEASING.md](docs/RELEASING.md) 에 있다.
