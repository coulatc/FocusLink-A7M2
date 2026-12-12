package cn.focuslink.camera;

// One bounded budget for the preferred channel, full scan and association retries.
final class HotspotRetry {
    private static final int[] DELAYS={1500,3000};
    private long deadline;
    private int retries;

    void begin(long now){
        deadline=now+45000;
        retries=0;
    }
    int remaining(long now){return (int)Math.max(0,deadline-now);}
    int nextDelay(long now){
        if(retries>=DELAYS.length||remaining(now)<DELAYS[retries]+5000)return -1;
        return DELAYS[retries++];
    }
    int count(){return retries;}
}
