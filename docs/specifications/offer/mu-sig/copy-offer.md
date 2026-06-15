# Copy of a MuSig offer

This specification defines what the copy of a MuSig offer contains. A user copies one of the user's own offers in the
list of the user's offers or in the offerbook, and the node publishes the copy as a new offer.

## Terms

- The source offer is the offer which the user copies.
- An account option of a MuSig offer names the payment account of the maker for one payment method of the offer. It
  contains the salted account ID and the salted account payload hash. Both are hashes over a value of the account and
  the ID of the offer.

## Rules

1. Only the maker of an offer can copy it.
2. The copy has a new offer ID, the date of the copy, and the offer version and the application version of the node
   which creates it.
3. The copy has the direction, the market, the amount, the price, the protocol types, the payment methods, the security
   deposit and the trade protocol version of the source offer.
4. The copy has one account option for each account option of the source offer, for the same payment account. The
   salted account ID and the salted account payload hash of this option are computed with the offer ID of the copy.
   The other fields of the option are those of the source offer.
5. If a payment account of the source offer does not exist anymore, or if its account payload does not match the
   salted account payload hash of the source offer anymore, the node creates no copy and tells the user.
6. The maker network ID of the copy is the network ID of the user profile of the maker, as for a newly created offer.
   If the node has no user identity for the maker of the source offer, it creates no copy and tells the user.
7. The node creates no copy which it cannot publish, and tells the user. It publishes an offer with the active identity
   whose whole network ID equals the maker network ID of the offer. After the user added a transport, the network ID of
   the identity has a new address map (see [identity by key](../../user/identity-by-key.md)) and no identity matches.
   In this state the node cannot publish a newly created offer either.
8. The node publishes the copy like a newly created offer. The source offer stays as it is.

## Reasons

- Rule 4: when an offer is taken, the maker finds its payment account with the salted account ID of the offer and the
  offer ID. The taker puts the salted account payload hash of the offer into the contract, and it is later compared
  with the hash over the account payload of the maker and the offer ID. An account option with the hashes of the
  source offer matches none of them for the offer ID of the copy, so the maker would reject every take of the copy.
- Rule 5: without the account the node cannot compute the hashes for the new offer ID. An account with a changed
  payload is not the account of the source offer: the copy would keep the countries and banks of the old payload and
  commit to the new one.
- Rule 6: the mediator and the arbitrator of a trade compare the maker network ID of the contract with the network ID
  of the user profile of the maker.
- Rule 7: the node stores a copy in the user's own offers before it publishes it. A copy which it cannot publish would
  stay there and fail at every republishing. The comparison of whole network IDs for publishing and for the dispute
  check is the behaviour of MuSig today. Rule 1 of [identity by key](../../user/identity-by-key.md) compares by ID for
  Bisq Easy; when MuSig follows it, rule 7 is not needed anymore.
