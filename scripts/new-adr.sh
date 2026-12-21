#!/bin/sh
# 사용: sh scripts/new-adr.sh correction-timing "정정 안내는 시청자 재생 시점에 맞춘다"
#  1번째: 파일 이름용 영문 소문자 요약 (한글 파일명은 OS·인코딩 문제가 있어 쓰지 않는다)
#  2번째: 문서 제목 (한글 가능)
set -e
slug=$1; title=$2
if [ -z "$slug" ] || [ -z "$title" ]; then
  echo '사용: sh scripts/new-adr.sh <영문-소문자-요약> "<한글 제목>"'; exit 1
fi
if ! printf '%s' "$slug" | grep -Eq '^[a-z0-9]+(-[a-z0-9]+)*$'; then
  echo "파일 이름 요약은 영문 소문자·숫자·하이픈만: $slug"; exit 1
fi
dir=docs/adr
last=$(ls "$dir" | grep -Eo '^[0-9]{4}' | sort -n | tail -1)
n=$(echo "${last:-0}" | sed 's/^0*//'); next=$(printf '%04d' $(( ${n:-0} + 1 )))
file="$dir/$next-$slug.md"
sed -e "s|^# NNNN\. .*|# $next. $title|" \
    -e "s|^상태: .*|상태: 제안|" \
    -e "s|^날짜:.*|날짜: $(date +%Y-%m-%d)|" \
    -e "s|^결정한 사람:.*|결정한 사람: $(git config user.name)|" \
    "$dir/0000-template.md" > "$file"
echo "만듦: $file"
