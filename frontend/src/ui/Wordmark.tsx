/** 살짝 기울어진 한 덩어리 로고. 과일의 잎만 반응한다. */
export function Wordmark() {
  return (
    <span className="inline-flex w-24 min-[360px]:w-27 md:w-31">
      <span className="sr-only">SALGU</span>
      <svg
        aria-hidden="true"
        viewBox="0 0 179 45"
        className="w-full fill-apricot"
      >
        <g transform="translate(6 6) skewX(-8)">
          <path d="M28 5 23 12Q19 8.2 13.8 8.2C10.1 8.2 10 10.9 13.7 12L19.1 13.6C33.4 17.9 28.2 34 13.7 34Q5.6 34 -1 28L4.3 21.7Q9.3 26 14.3 26C18 26 18.4 23.2 14.7 22L9.2 20.4C-4.8 16.3 0.3 0.3 14.6 0.3Q22.2 0.3 28 5Z" />
          <path
            fillRule="evenodd"
            d="M23.7 33 36.6 1H48L60 33H49.4L47.6 27.7H36L34 33ZM38.5 20.2H45.1L42 10.4Z"
          />
          <path d="M61 1H70.7V24.3H83V33H61Z" />
          <path d="M113.3 6.2 107 12.6C100.5 5.5 92.6 9.4 92.6 17.1Q92.6 27.4 104.8 25.1V21.3H99.6V14.5H114V30Q108.7 34 100.4 34C76.3 34 77.3 0.3 100.2 0.3Q108.5 0.3 113.3 6.2Z" />
          <path d="M116.5 1H126.2V18.9C126.2 27.5 137.3 27.5 137.3 18.9V1H147V19C147 39 116.5 39 116.5 19Z" />
        </g>
        <g className="salgu-leaf">
          <path className="fill-leaf" d="M162 15Q159 3 175 2Q174 14 162 15Z" />
          <path className="fill-leaf" d="M162 15Q154 14 154 6Q163 6 162 15Z" />
        </g>
        <path d="M162 17C146 12 146 39 159 39Q162 40 165 39C180 37 178 12 162 17Z" />
        <path
          className="fill-honey"
          d="M154 22Q157 17 163 20Q158 22 156 29Q152 29 154 22Z"
        />
      </svg>
    </span>
  );
}
