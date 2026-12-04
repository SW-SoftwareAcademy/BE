package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.entity.ParticipationWallet;
import com.jogakbo.domain.participation.repository.ParticipationWalletRepository;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.circle.CircleClient;
import com.jogakbo.domain.web3.dto.WalletResponses;
import com.jogakbo.domain.web3.dto.Web3Requests;
import com.jogakbo.domain.web3.entity.EscrowEventLog;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowEventRepository;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.global.common.PageInfo;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Circle 사용자 제어형 지갑의 로그인 · 생성 · 조회. 지갑을 처음 조회한 회원에게 주소를 묶고,
 * 이미 등록된 주소는 바꾸지 않는다. 외부 호출은 DB 트랜잭션 밖에서 한다.
 */
@Service
public class BuyerWalletService {
    private static final int USDC_DECIMALS = 6;
    private static final String EXPLORER = "https://sepolia.basescan.org/tx/";
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,40}(\\.\\d{1,40})?");

    private final MemberAccess members;
    private final ParticipationWalletRepository wallets;
    private final CircleClient circle;
    private final Web3Settings settings;
    private final EscrowOrderRepository orders;
    private final EscrowEventRepository events;
    private final TransactionTemplate transaction;

    public BuyerWalletService(MemberAccess members, ParticipationWalletRepository wallets, CircleClient circle,
                              Web3Settings settings, EscrowOrderRepository orders, EscrowEventRepository events,
                              PlatformTransactionManager manager) {
        this.members = members;
        this.wallets = wallets;
        this.circle = circle;
        this.settings = settings;
        this.orders = orders;
        this.events = events;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setIsolationLevel(Isolation.READ_COMMITTED.value());
    }

    public WalletResponses.Session session(Long memberId) {
        members.findUser(memberId);
        var session = circle.pinSession("jogakbo-member-" + memberId);
        return new WalletResponses.Session(session.userToken(), session.encryptionKey());
    }

    public WalletResponses.EmailOtp emailOtp(Long memberId, Web3Requests.EmailOtp request) {
        var member = members.findUser(memberId);
        String email = request.email() == null ? "" : request.email().strip();
        String deviceId = request.deviceId() == null ? "" : request.deviceId().strip();
        if (!EMAIL.matcher(email).matches() || deviceId.isEmpty() || deviceId.length() > 200) {
            throw new Web3Exception(Web3ErrorCode.INVALID, "이메일과 기기 정보를 확인해 주세요.");
        }
        if (!email.equalsIgnoreCase(member.getEmail())) {
            throw new Web3Exception(Web3ErrorCode.FORBIDDEN, "조각보 계정 이메일로만 지갑에 로그인할 수 있어요.");
        }
        var session = circle.emailToken(email, deviceId);
        return new WalletResponses.EmailOtp(session.deviceToken(), session.deviceEncryptionKey(), session.otpToken());
    }

    /** Web3 서버가 Circle 에서 확인한 지갑을 로그인한 회원에게 묶는다. 회원은 토큰으로만 정한다. */
    public WalletResponses.Registered register(Long memberId, Web3Requests.WalletReport request) {
        members.findUser(memberId);
        if (!CircleClient.BLOCKCHAIN.equals(request.blockchain())) {
            throw new Web3Exception(Web3ErrorCode.INVALID, "BASE-SEPOLIA 지갑만 등록할 수 있어요.");
        }
        String address;
        try {
            address = EscrowAbi.address(request.address());
        } catch (IllegalArgumentException invalid) {
            throw new Web3Exception(Web3ErrorCode.INVALID, "지갑 주소를 확인해 주세요.");
        }
        bind(memberId, address);
        return new WalletResponses.Registered(address, CircleClient.BLOCKCHAIN);
    }

    public WalletResponses.Creation create(Long memberId, String userToken) {
        members.findUser(memberId);
        var challenge = circle.initializeUser(userToken);
        return new WalletResponses.Creation(challenge.orElse(null), challenge.isEmpty());
    }

    public WalletResponses.Wallet me(Long memberId, String userToken) {
        var wallet = requireWallet(memberId, userToken);
        return new WalletResponses.Wallet(wallet.walletId(), wallet.address(), wallet.blockchain(), wallet.accountType());
    }

    /** userToken 의 Base Sepolia 지갑을 확인하고 회원에게 묶는다. */
    public CircleClient.Wallet requireWallet(Long memberId, String userToken) {
        members.findUser(memberId);
        var wallet = circle.wallet(userToken)
                .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND, "아직 지갑이 없어요."));
        bind(memberId, EscrowAbi.address(wallet.address()));
        return wallet;
    }

    public WalletResponses.Balance balance(Long memberId, String userToken) {
        var wallet = requireWallet(memberId, userToken);
        BigInteger amount = BigInteger.ZERO;
        BigInteger gas = BigInteger.ZERO;
        for (var row : circle.balances(userToken, wallet.walletId())) {
            if (row.nativeToken()) gas = units(row.amount(), 18);
            else if (isUsdc(row)) amount = units(row.amount(), USDC_DECIMALS);
        }
        return new WalletResponses.Balance("USDC", USDC_DECIMALS, amount.toString(), gas.toString());
    }

    /** 에스크로 USDC 잔액(최소 단위). */
    public BigInteger usdcBalance(String userToken, String walletId) {
        return circle.balances(userToken, walletId).stream().filter(row -> !row.nativeToken() && isUsdc(row))
                .map(row -> units(row.amount(), USDC_DECIMALS)).findFirst().orElse(BigInteger.ZERO);
    }

    public WalletResponses.Transactions transactions(Long memberId, String userToken, String page, String size) {
        int number = pageNumber(page, 0, 1000);
        int requested = pageNumber(size, 20, 50);
        int length = requested == 0 ? 20 : requested;
        var wallet = requireWallet(memberId, userToken);
        var all = activities(userToken, wallet);
        long offset = Math.min((long) number * length, all.size());
        var content = all.subList((int) offset, (int) Math.min(offset + length, all.size()));
        return new WalletResponses.Transactions(List.copyOf(content),
                new PageInfo(number, length, all.size(), (all.size() + length - 1) / length));
    }

    private List<WalletResponses.Transaction> activities(String userToken, CircleClient.Wallet wallet) {
        var rows = circle.transactions(userToken, wallet.walletId());
        if (rows.isEmpty()) return List.of();
        var balances = circle.balances(userToken, wallet.walletId());
        var usdcTokens = balances.stream().filter(row -> !row.nativeToken() && isUsdc(row))
                .map(CircleClient.TokenBalance::tokenId).filter(Objects::nonNull).collect(Collectors.toSet());
        var gasTokens = balances.stream().filter(CircleClient.TokenBalance::nativeToken)
                .map(CircleClient.TokenBalance::tokenId).filter(Objects::nonNull).collect(Collectors.toSet());
        var hashes = rows.stream().map(row -> hash(row.txHash())).filter(Objects::nonNull).distinct().toList();
        Map<String, List<EscrowEventLog>> byHash = hashes.isEmpty() ? Map.of()
                : events.findByTxHashIn(hashes).stream().collect(Collectors.groupingBy(EscrowEventLog::getTxHash));
        var orderIds = byHash.values().stream().flatMap(List::stream).map(EscrowEventLog::getOrderId).distinct().toList();
        var myOrders = new HashMap<String, EscrowOrder>();
        if (!orderIds.isEmpty()) {
            String address = EscrowAbi.address(wallet.address());
            orders.findByOrderIdIn(orderIds).stream().filter(order -> order.getBuyer().equals(address))
                    .forEach(order -> myOrders.put(order.getOrderId(), order));
        }
        var result = new ArrayList<WalletResponses.Transaction>();
        for (var row : rows) {
            String txHash = hash(row.txHash());
            EscrowEventLog escrow = null;
            String kind = null;
            String direction = null;
            for (var event : txHash == null ? List.<EscrowEventLog>of() : byHash.getOrDefault(txHash, List.of())) {
                if (!myOrders.containsKey(event.getOrderId())) continue;
                switch (EscrowAbi.Kind.valueOf(event.getKind())) {
                    case DEPOSITED -> { kind = "DEPOSIT"; direction = "OUT"; }
                    case REFUNDED -> { kind = "REFUND"; direction = "IN"; }
                    case RELEASED -> { kind = "RELEASE"; direction = "NONE"; }
                    case DISPUTED -> { kind = "DISPUTE"; direction = "NONE"; }
                    case CREATED, SHIPPED, DELIVERED, AUTO_CONFIRMED -> { continue; }
                }
                escrow = event;
                break;
            }
            if (escrow == null) {
                // 가스비 ETH 등 USDC 가 아닌 이체는 USDC 금액으로 보이지 않게 뺀다. approve 같은 계약 실행도 뺀다.
                if (!"TRANSFER".equals(row.operation()) || gasTokens.contains(row.tokenId())
                        || (!usdcTokens.isEmpty() && row.tokenId() != null && !usdcTokens.contains(row.tokenId()))) continue;
                kind = "TRANSFER";
                direction = "INBOUND".equals(row.transactionType()) ? "IN" : "OUT";
            }
            var order = escrow == null ? null : myOrders.get(escrow.getOrderId());
            String amount = escrow != null && escrow.getAmountUnits() != null ? escrow.getAmountUnits()
                    : displayUnits(row.amount());
            result.add(new WalletResponses.Transaction(row.txHash(), kind, direction,
                    order == null ? null : order.getOrderId(), order == null ? null : order.getParticipationId(), amount,
                    status(row.state()), korean(row.createDate()), txHash == null ? null : EXPLORER + txHash));
        }
        return result;
    }

    private void bind(Long memberId, String address) {
        try {
            transaction.executeWithoutResult(status -> {
                members.lockUser(memberId);
                var owner = wallets.findByAddressIgnoreCase(address);
                if (owner.isPresent() && !owner.get().getMemberId().equals(memberId)) throw new Web3Exception(Web3ErrorCode.FORBIDDEN);
                var mine = wallets.findByMemberId(memberId);
                if (mine.isPresent()) {
                    if (!mine.get().getAddress().equalsIgnoreCase(address)
                            || !CircleClient.BLOCKCHAIN.equals(mine.get().getNetwork())) {
                        throw new Web3Exception(Web3ErrorCode.CONFLICT, "이 계정에는 다른 지갑이 이미 연결돼 있어요.");
                    }
                    return;
                }
                wallets.save(ParticipationWallet.bind(memberId, address, CircleClient.BLOCKCHAIN));
            });
        } catch (DataIntegrityViolationException taken) {
            throw new Web3Exception(Web3ErrorCode.FORBIDDEN);
        }
    }

    private boolean isUsdc(CircleClient.TokenBalance row) {
        return row.tokenAddress() != null && row.tokenAddress().equalsIgnoreCase(settings.usdc());
    }

    private static BigInteger units(String amount, int decimals) {
        if (amount == null || !AMOUNT.matcher(amount).matches()) throw new Web3Exception(Web3ErrorCode.CIRCLE_ERROR);
        return new BigDecimal(amount).movePointRight(decimals).setScale(0, RoundingMode.DOWN).toBigIntegerExact();
    }

    private static String displayUnits(String amount) {
        return amount == null || !AMOUNT.matcher(amount).matches() ? "0" : units(amount, USDC_DECIMALS).toString();
    }

    private static String hash(String value) {
        return value != null && value.matches("0x[0-9a-fA-F]{64}") ? value.toLowerCase(Locale.ROOT) : null;
    }

    private static String status(String state) {
        return switch (state) {
            case "COMPLETE", "CONFIRMED" -> "CONFIRMED";
            case "FAILED", "CANCELLED", "DENIED" -> "FAILED";
            default -> "PENDING";
        };
    }

    private static String korean(String createDate) {
        if (createDate == null) return null;
        try {
            return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                    Instant.parse(createDate).atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime());
        } catch (DateTimeParseException unknown) {
            return null;
        }
    }

    private static int pageNumber(String value, int fallback, int maximum) {
        if (value == null) return fallback;
        try {
            int number = Integer.parseInt(value);
            if (number >= 0 && number <= maximum) return number;
        } catch (NumberFormatException ignored) {
            // 아래의 같은 입력 오류로 처리한다.
        }
        throw new Web3Exception(Web3ErrorCode.INVALID, "페이지 값을 확인해 주세요.");
    }
}
