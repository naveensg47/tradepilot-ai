export function AssetMark({ symbol }: { symbol: string }) {
  const btc = symbol === 'BTCUSD'
  const gold = symbol === 'XAUTUSD' || symbol === 'PAXGUSD'
  return (
    <span aria-hidden className={'asset-mark ' + (btc ? 'btc' : gold ? 'gold' : '')}>
      {gold ? (
        <svg width="22" height="22" viewBox="0 0 24 24" fill="currentColor">
          <path d="M9 5h6l1.7 6H7.3zM4 13h6l1.6 6H2.4zM14 13h6l1.6 6h-9.2z" />
        </svg>
      ) : btc ? (
        '₿'
      ) : (
        symbol[0]
      )}
    </span>
  )
}
