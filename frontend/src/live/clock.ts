/** 앞뒤를 견줄 때. PC의 시계는 뒤로 갈 수 있어 화면을 연 뒤로 흐른 밀리초를 쓴다. 다른 화면이나 서버의 시각과는 견줄 수 없다. */
export const clock = () => performance.now();
