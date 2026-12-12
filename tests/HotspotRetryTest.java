package cn.focuslink.camera;

public class HotspotRetryTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        HotspotRetry policy=new HotspotRetry();
        policy.begin(1000);
        check(policy.remaining(5200)==40800);
        check(policy.nextDelay(8000)==1500);
        check(policy.nextDelay(12600)==3000);
        check(policy.nextDelay(17000)==-1);
        check(policy.count()==2);
        policy.begin(50000);
        check(policy.count()==0);
        check(policy.nextDelay(90000)==-1);
        check(policy.remaining(100000)==0);
        check(policy.remaining(5000000000L)==0);
        System.out.println("PASS: bounded association retries, fresh request, elapsed deadline");
    }
}
