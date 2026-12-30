# 릴리즈하는 법

1. `main` 의 CI 가 통과했는지 확인하고, macOS 시험을 직접 돌린다: `gh workflow run macos.yml`
2. 태그를 만들어 푸시한다. 모양은 `v1.2.3` 만 된다.

   ```bash
   git switch main && git pull
   git tag v0.1.0 && git push origin v0.1.0
   ```

3. [Release 작업](../.github/workflows/release.yml)이 Windows, Linux, macOS 에서 시험하고 실행 파일을 만들어 **초안**으로 올린다. 초안은 저장소에 쓸 권한이 있는 사람에게만 보인다.
4. 초안에서 설명을 다듬고, 파일을 하나 내려받아 실행해 본 뒤 Publish 를 누른다.

잘못 만들었으면 공개하기 전에 초안과 태그를 지우고 다시 한다. **공개한 버전의 파일은 바꾸지 않고** 다음 번호로 새로 낸다.

## 처음 공개할 때 한 번만

- 저장소 전체 이력에서 개인 정보와 비밀 검사
- 이름의 상표와 도메인 확인
- 저장소를 공개로 바꾸고 Settings → Security 에서 Private vulnerability reporting 켜기. `SECURITY.md` 가 이 기능을 가리킨다
- README 의 설치 방법을 Releases 에서 내려받는 것으로 바꾸기
- macOS 시험을 `ci.yml` 에 넣기. 공개 저장소에서는 무료이다

## 라이브러리를 바꿀 때

실행 파일에 든 라이브러리는 [THIRD-PARTY.md](../THIRD-PARTY.md) 에 적혀 있어야 한다. 빠지면 빌드가 실패한다. 라이선스를 확인하고 표에 더한다. 고지문(NOTICE)이나 저작권 표시를 요구하면 그 글도 더한다.
