# PRU-04 (RHE-64): what zap-baseline.py does not have options for. It runs before the spider starts and stops the
# analysis if a setting was not taken.


def zap_started(zap, target):
    def call(path, **parameters):
        return zap._request(zap.base + path, parameters)

    call('network/action/addRateLimitRule/', description='one per second', enabled='true', matchRegex='true',
         matchString='.*', requestsPerSecond='1', groupBy='rule')
    rules = call('network/view/getRateLimitRules/')['getRateLimitRules']
    if not any(rule['enabled'] and rule['requestsPerSecond'] == 1 for rule in rules):
        raise RuntimeError('The pause between requests was not set')

    zap.spider.set_option_process_form(False)
    zap.spider.set_option_post_form(False)
    zap.spider.set_option_thread_count(1)
    if 'true' in (zap.spider.option_process_form, zap.spider.option_post_form):
        raise RuntimeError('The spider would send forms')
