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
5. The node creates no copy and tells the user if a payment account of the source offer does not exist anymore, if
   more than one account has the account ID of an account option of the source offer, or if the account payload does
   not match the salted account payload hash of the source offer anymore.
6. The maker network ID of the copy is the network ID of the user profile of the maker, as for a newly created offer.
   If the node has no user identity for the maker of the source offer, it creates no copy and tells the user.
7. The node creates no copy which it cannot publish, and tells the user. It publishes an offer with the active identity
   whose whole network ID equals the maker network ID of the offer. After the user added a transport, the network ID of
   the identity has a new address map (see [identity by key](../../user/identity-by-key.md)) and no identity matches.
   In this state the node cannot publish a newly created offer either.
8. The node creates no copy and tells the user if the amount of the source offer is outside the amount limits which
   the create offer process applies to the maker now (see [create offer](create-offer.md), "Amount limits"), or if a
   market price which these limits need is missing or older than 12 hours. As in the create offer process, the limits
   in USD are converted with the price of the offer: the fixed price of a fixed price offer, otherwise the current
   market price with the percentage of the offer. There is no tolerance: an offer which was created at a limit is
   outside of it after the price moved against it. The limits are compared on the side on which the offer stores its
   amount. A limit which is too large to store as an amount on that side is above every amount of the offer.
9. The node publishes the copy like a newly created offer. The source offer stays as it is.
10. If the data store did not accept the copy for publishing, or publishing failed, the node tells the user that the
    copy is saved and that it publishes the copy again later. The node does not check whether a peer received the
    copy, as for a newly created offer.

## Reasons

- Rule 4: when an offer is taken, the maker finds its payment account with the salted account ID of the offer and the
  offer ID. The taker puts the salted account payload hash of the offer into the contract, and it is later compared
  with the hash over the account payload of the maker and the offer ID. An account option with the hashes of the
  source offer matches none of them for the offer ID of the copy, so the maker would reject every take of the copy.
- Rule 5: without the account the node cannot compute the hashes for the new offer ID. An account with a changed
  payload is not the account of the source offer: the copy would keep the countries and banks of the old payload and
  commit to the new one. Several accounts can have the same ID, for example after an import of one account under two
  names. The maker finds its account by the salted account ID alone when the offer is taken, and fails if more than
  one account matches, also when the payloads differ.
- Rule 6: the mediator and the arbitrator of a trade compare the maker network ID of the contract with the network ID
  of the user profile of the maker.
- Rule 7: the node stores a copy in the user's own offers before it publishes it. A copy which it cannot publish would
  stay there and fail at every republishing. The comparison of whole network IDs for publishing and for the dispute
  check is the behaviour of MuSig today. Rule 1 of [identity by key](../../user/identity-by-key.md) compares by ID for
  Bisq Easy; when MuSig follows it, rule 7 is not needed anymore.
- Rule 8: a copy is a new offer. An amount in Bitcoin which was within the limits when the source offer was created can
  be above them at a higher price, for example above the limit of a buyer of Bitcoin. The price of a fixed price
  offer does not move, so its copy is within the limits as long as the limits are the same.
  The market price service keeps prices older than 12 hours, and the maker rejects a take when the BTC/USD price is
  that old. The copy check applies the same age to every market price it needs.
- Rule 10: the node stores an offer in the user's own offers before it publishes it, and it publishes the stored
  offers again every hour. If the data store rejects the copy, publishing completes without an error. Without a
  message the user would copy the offer again and create one more offer.
