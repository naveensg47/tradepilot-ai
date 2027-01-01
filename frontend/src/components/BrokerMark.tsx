import type { Broker } from '../lib/brokers'

/** The first letter of a broker on its own colour; drawn by us, not the broker's logo. */
export function BrokerMark({ broker }: { broker: Broker }) {
  return (
    <span aria-hidden className={`broker-mark ${broker.id}`}>
      {broker.name.charAt(0)}
    </span>
  )
}
